package com.oneai.graph;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.CreateEdgeRequest;
import com.oneai.contract.graph.GraphDtos.CreateInstanceRequest;
import com.oneai.contract.graph.GraphDtos.EdgeDto;
import com.oneai.contract.graph.GraphDtos.GraphEdge;
import com.oneai.contract.graph.GraphDtos.GraphNode;
import com.oneai.contract.graph.GraphDtos.GraphSlice;
import com.oneai.contract.graph.GraphDtos.InstanceDto;
import com.oneai.contract.graph.GraphDtos.PageResult;
import com.oneai.contract.graph.GraphDtos.PropertyDef;
import com.oneai.contract.graph.GraphDtos.SearchHit;
import com.oneai.contract.graph.GraphDtos.SearchResponse;
import com.oneai.contract.graph.GraphDtos.UpdateInstanceRequest;
import com.oneai.dal.entity.OntologyEdgeEntity;
import com.oneai.dal.entity.OntologyGroupEntity;
import com.oneai.dal.entity.OntologyInstanceEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyEdgeRepository;
import com.oneai.dal.repo.OntologyGroupRepository;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import com.oneai.graph.model.TypeDefinition;
import com.oneai.graph.query.GraphIndexer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 本体数据：对象实例、关系实例与本体搜索。
 */
@Service
public class OntologyInstanceService {

    private static final Logger log = LoggerFactory.getLogger(OntologyInstanceService.class);

    private static final int MAX_PAGE_SIZE = 200;
    private static final int MAX_SLICE_NODES = 300;

    private final OntologyInstanceRepository instanceRepository;
    private final OntologyEdgeRepository edgeRepository;
    private final OntologyTypeRepository typeRepository;
    private final OntologyGroupRepository groupRepository;
    private final OntologyHistoryService historyService;
    private final GraphIndexer graphIndexer;
    private final OntologyVectorService vectorService;
    private final OntologyRuleService ruleService;
    private final ObjectMapper objectMapper;
    private final String searchMode;
    /** 全文索引是否可用：首次失败后不再重试，避免每次检索都触发一次异常。 */
    private final AtomicBoolean fullTextAvailable = new AtomicBoolean(true);

    public OntologyInstanceService(OntologyInstanceRepository instanceRepository,
                                   OntologyEdgeRepository edgeRepository,
                                   OntologyTypeRepository typeRepository,
                                   OntologyGroupRepository groupRepository,
                                   OntologyHistoryService historyService,
                                   GraphIndexer graphIndexer,
                                   OntologyVectorService vectorService,
                                   OntologyRuleService ruleService,
                                   ObjectMapper objectMapper,
                                   @Value("${oneai.graph.search.mode:auto}") String searchMode) {
        this.instanceRepository = instanceRepository;
        this.edgeRepository = edgeRepository;
        this.typeRepository = typeRepository;
        this.groupRepository = groupRepository;
        this.historyService = historyService;
        this.graphIndexer = graphIndexer;
        this.vectorService = vectorService;
        this.ruleService = ruleService;
        this.objectMapper = objectMapper;
        this.searchMode = searchMode == null ? "auto" : searchMode.trim().toLowerCase();
    }

    // ---------- 实例 ----------

    public List<InstanceDto> listInstances(String tenantId, String spaceId, String typeId) {
        Map<String, OntologyTypeEntity> types = typeIndex(tenantId, spaceId);
        List<OntologyInstanceEntity> entities = (typeId == null || typeId.isBlank())
                ? instanceRepository.findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId)
                : instanceRepository.findByTenantIdAndSpaceIdAndTypeIdOrderByUpdatedAtDesc(tenantId, spaceId, typeId);
        return entities.stream().map(e -> toDto(e, types)).toList();
    }

    /**
     * 分页读取实例：列表页与画布都走这里，避免一次把全量数据拉进浏览器。
     */
    public PageResult<InstanceDto> pageInstances(String tenantId, String spaceId, String typeId,
                                                 String keyword, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, size));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "updatedAt"));
        boolean hasType = typeId != null && !typeId.isBlank();
        boolean hasKeyword = keyword != null && !keyword.isBlank();
        String kw = hasKeyword ? keyword.trim() : "";

        Page<OntologyInstanceEntity> result;
        if (hasType && hasKeyword) {
            result = instanceRepository.findByTenantIdAndSpaceIdAndTypeIdAndSearchTextContainingIgnoreCase(
                    tenantId, spaceId, typeId, kw, pageable);
        } else if (hasType) {
            result = instanceRepository.findByTenantIdAndSpaceIdAndTypeId(tenantId, spaceId, typeId, pageable);
        } else if (hasKeyword) {
            result = instanceRepository.findByTenantIdAndSpaceIdAndSearchTextContainingIgnoreCase(
                    tenantId, spaceId, kw, pageable);
        } else {
            result = instanceRepository.findByTenantIdAndSpaceId(tenantId, spaceId, pageable);
        }

        Map<String, OntologyTypeEntity> types = typeIndex(tenantId, spaceId);
        List<InstanceDto> items = result.getContent().stream().map(e -> toDto(e, types)).toList();
        return PageResult.of(items, result.getTotalElements(), safePage, safeSize);
    }

    /**
     * 画布用的有界子图：先取最近的一批实例，再只保留两端都在集合内的关系。
     *
     * <p>与其把全量节点灌进力导向布局，不如显式限制规模；超出部分由前端翻页或按类型过滤。</p>
     */
    public GraphSlice slice(String tenantId, String spaceId, String typeId, String keyword, int limit) {
        int size = Math.max(1, Math.min(MAX_SLICE_NODES, limit));
        Pageable pageable = PageRequest.of(0, size, Sort.by(Sort.Direction.DESC, "updatedAt"));
        boolean hasType = typeId != null && !typeId.isBlank();
        boolean hasKeyword = keyword != null && !keyword.isBlank();
        String kw = hasKeyword ? keyword.trim() : "";

        Page<OntologyInstanceEntity> page;
        if (hasType && hasKeyword) {
            page = instanceRepository.findByTenantIdAndSpaceIdAndTypeIdAndSearchTextContainingIgnoreCase(
                    tenantId, spaceId, typeId, kw, pageable);
        } else if (hasType) {
            page = instanceRepository.findByTenantIdAndSpaceIdAndTypeId(tenantId, spaceId, typeId, pageable);
        } else if (hasKeyword) {
            page = instanceRepository.findByTenantIdAndSpaceIdAndSearchTextContainingIgnoreCase(
                    tenantId, spaceId, kw, pageable);
        } else {
            page = instanceRepository.findByTenantIdAndSpaceId(tenantId, spaceId, pageable);
        }

        List<OntologyInstanceEntity> instances = page.getContent();
        if (instances.isEmpty()) {
            return new GraphSlice(List.of(), List.of(), List.of(), false);
        }
        Set<String> ids = new LinkedHashSet<>();
        for (OntologyInstanceEntity instance : instances) {
            ids.add(instance.getId());
        }

        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        Map<String, OntologyTypeEntity> types = typeIndex(tenantId, spaceId);
        for (OntologyInstanceEntity instance : instances) {
            OntologyTypeEntity type = types.get(instance.getTypeId());
            nodes.put(instance.getId(), new GraphNode(
                    instance.getId(),
                    instance.getTypeId(),
                    type == null ? "" : type.getApiName(),
                    type == null ? "" : type.getDisplayName(),
                    instance.getTitle(),
                    instance.getBusinessKey(),
                    0,
                    readJson(instance.getPropertiesJson())));
        }

        Map<String, GraphEdge> edges = new LinkedHashMap<>();
        for (OntologyEdgeEntity edge : edgeRepository.findByFromIdIn(tenantId, spaceId, ids)) {
            if (!ids.contains(edge.getToId()) || !nodes.containsKey(edge.getToId())) {
                continue;
            }
            edges.putIfAbsent(edge.getId(), toGraphEdge(edge, types));
        }
        for (OntologyEdgeEntity edge : edgeRepository.findByToIdIn(tenantId, spaceId, ids)) {
            if (!ids.contains(edge.getFromId()) || !nodes.containsKey(edge.getFromId())) {
                continue;
            }
            edges.putIfAbsent(edge.getId(), toGraphEdge(edge, types));
        }

        return new GraphSlice(new ArrayList<>(nodes.values()), new ArrayList<>(edges.values()),
                List.copyOf(ids), page.getTotalElements() > size);
    }

    private GraphEdge toGraphEdge(OntologyEdgeEntity edge, Map<String, OntologyTypeEntity> types) {
        OntologyTypeEntity relation = types.get(edge.getRelationTypeId());
        return new GraphEdge(
                edge.getId(),
                edge.getRelationTypeId(),
                relation == null ? "" : relation.getDisplayName(),
                edge.getFromId(),
                edge.getToId(),
                true);
    }

    /**
     * 关系分页：实例详情只展示与它相关的关系，避免整空间全量。
     */
    public PageResult<EdgeDto> pageEdges(String tenantId, String spaceId, String instanceId,
                                         int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, size));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<OntologyEdgeEntity> result = (instanceId == null || instanceId.isBlank())
                ? edgeRepository.findByTenantIdAndSpaceId(tenantId, spaceId, pageable)
                : edgeRepository.pageByInstance(tenantId, spaceId, instanceId, pageable);

        Map<String, OntologyTypeEntity> types = typeIndex(tenantId, spaceId);
        Map<String, String> titles = instanceTitles(result.getContent());
        List<EdgeDto> items = result.getContent().stream()
                .map(e -> toEdgeDto(e, types, titles))
                .toList();
        return PageResult.of(items, result.getTotalElements(), safePage, safeSize);
    }

    public InstanceDto getInstance(String tenantId, String instanceId) {
        OntologyInstanceEntity entity = requireInstance(tenantId, instanceId);
        return toDto(entity, typeIndex(tenantId, entity.getSpaceId()));
    }

    @Transactional
    public InstanceDto createInstance(String tenantId, String spaceId, CreateInstanceRequest request,
                                      String operatorId) {
        OntologyTypeEntity type = typeRepository.findByIdAndTenantId(request.typeId(), tenantId)
                .orElseThrow(() -> ApiException.notFound("对象类型不存在"));
        if (!OntologyTypeService.KIND_OBJECT.equals(type.getKind())) {
            throw ApiException.validation("只有对象类型可以创建实例");
        }
        instanceRepository.findByTenantIdAndSpaceIdAndTypeIdAndBusinessKey(
                tenantId, spaceId, request.typeId(), request.businessKey().trim()).ifPresent(existing -> {
            throw ApiException.conflict("该类型下业务主键已存在：" + request.businessKey());
        });

        Map<String, Object> properties = request.properties() == null ? Map.of() : request.properties();
        validateProperties(type, properties);
        ruleService.enforceConstraints(tenantId, spaceId, request.typeId(), properties, request.title());

        OntologyInstanceEntity entity = new OntologyInstanceEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setSpaceId(spaceId);
        entity.setTypeId(request.typeId());
        entity.setBusinessKey(request.businessKey().trim());
        entity.setTitle(request.title().trim());
        entity.setPropertiesJson(writeJson(properties));
        entity.setSearchText(buildSearchText(request.title(), request.businessKey(), properties));
        entity.setSource("MANUAL");
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(entity.getCreatedAt());
        instanceRepository.save(entity);

        graphIndexer.upsertInstance(entity);
        refreshTypeCount(tenantId, spaceId, request.typeId());
        vectorService.invalidate(tenantId, spaceId);

        InstanceDto dto = toDto(entity, typeIndex(tenantId, spaceId));
        historyService.record(tenantId, spaceId, "INSTANCE", entity.getId(), entity.getTitle(), "CREATE",
                null, dto, operatorId);
        return dto;
    }

    @Transactional
    public InstanceDto updateInstance(String tenantId, String spaceId, String instanceId,
                                      UpdateInstanceRequest request, String operatorId) {
        OntologyInstanceEntity entity = requireInstance(tenantId, instanceId);
        InstanceDto before = toDto(entity, typeIndex(tenantId, spaceId));

        if (request.title() != null && !request.title().isBlank()) {
            entity.setTitle(request.title().trim());
        }
        if (request.properties() != null) {
            OntologyTypeEntity type = typeRepository.findByIdAndTenantId(entity.getTypeId(), tenantId)
                    .orElseThrow(() -> ApiException.notFound("对象类型不存在"));
            validateProperties(type, request.properties());
            ruleService.enforceConstraints(tenantId, spaceId, entity.getTypeId(), request.properties(),
                    request.title() == null ? entity.getTitle() : request.title());
            entity.setPropertiesJson(writeJson(request.properties()));
        }
        entity.setSearchText(buildSearchText(entity.getTitle(), entity.getBusinessKey(),
                readJson(entity.getPropertiesJson())));
        entity.setUpdatedAt(Instant.now());
        instanceRepository.save(entity);
        graphIndexer.upsertInstance(entity);
        vectorService.invalidate(tenantId, spaceId);

        InstanceDto after = toDto(entity, typeIndex(tenantId, spaceId));
        historyService.record(tenantId, spaceId, "INSTANCE", entity.getId(), entity.getTitle(), "UPDATE",
                before, after, operatorId);
        return after;
    }

    @Transactional
    public void deleteInstance(String tenantId, String spaceId, String instanceId, String operatorId) {
        OntologyInstanceEntity entity = requireInstance(tenantId, instanceId);
        InstanceDto before = toDto(entity, typeIndex(tenantId, spaceId));

        edgeRepository.deleteAll(edgeRepository.findByFromId(tenantId, spaceId, instanceId));
        edgeRepository.deleteAll(edgeRepository.findByToId(tenantId, spaceId, instanceId));
        instanceRepository.delete(entity);
        graphIndexer.deleteInstance(tenantId, spaceId, instanceId);
        refreshTypeCount(tenantId, spaceId, entity.getTypeId());
        vectorService.invalidate(tenantId, spaceId);

        historyService.record(tenantId, spaceId, "INSTANCE", instanceId, entity.getTitle(), "DELETE",
                before, null, operatorId);
    }

    // ---------- 关系 ----------

    public List<EdgeDto> listEdges(String tenantId, String spaceId, String instanceId) {
        Map<String, OntologyTypeEntity> types = typeIndex(tenantId, spaceId);
        List<OntologyEdgeEntity> edges;
        if (instanceId == null || instanceId.isBlank()) {
            edges = edgeRepository.findByTenantIdAndSpaceId(tenantId, spaceId);
        } else {
            List<OntologyEdgeEntity> merged = new ArrayList<>(
                    edgeRepository.findByFromId(tenantId, spaceId, instanceId));
            merged.addAll(edgeRepository.findByToId(tenantId, spaceId, instanceId));
            edges = merged;
        }
        Map<String, String> titles = instanceTitles(edges);
        return edges.stream().map(e -> toEdgeDto(e, types, titles)).toList();
    }

    @Transactional
    public EdgeDto createEdge(String tenantId, String spaceId, CreateEdgeRequest request, String operatorId) {
        OntologyTypeEntity relation = typeRepository.findByIdAndTenantId(request.relationTypeId(), tenantId)
                .orElseThrow(() -> ApiException.notFound("关系类型不存在"));
        if (!OntologyTypeService.KIND_RELATION.equals(relation.getKind())) {
            throw ApiException.validation("只有关系类型可以创建关系实例");
        }
        OntologyInstanceEntity from = requireInstance(tenantId, request.fromId());
        OntologyInstanceEntity to = requireInstance(tenantId, request.toId());
        validateRelationEndpoints(relation, from, to);

        // 同一对实例之间重复建同类型关系没有语义，还可能污染多跳查询，直接拦掉
        edgeRepository.findFirstByTenantIdAndSpaceIdAndRelationTypeIdAndFromIdAndToId(
                tenantId, spaceId, request.relationTypeId(), request.fromId(), request.toId())
                .ifPresent(existing -> {
                    throw ApiException.conflict("关系已存在：同一对实例之间已有该类型的关系");
                });

        OntologyEdgeEntity entity = new OntologyEdgeEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setSpaceId(spaceId);
        entity.setRelationTypeId(request.relationTypeId());
        entity.setFromId(request.fromId());
        entity.setToId(request.toId());
        entity.setPropertiesJson(writeJson(request.properties() == null ? Map.of() : request.properties()));
        entity.setSource("MANUAL");
        entity.setCreatedAt(Instant.now());
        edgeRepository.save(entity);
        graphIndexer.upsertEdge(entity);

        EdgeDto dto = toEdgeDto(entity, typeIndex(tenantId, spaceId), instanceTitles(List.of(entity)));
        historyService.record(tenantId, spaceId, "EDGE", entity.getId(),
                relation.getDisplayName(), "CREATE", null, dto, operatorId);
        return dto;
    }

    @Transactional
    public void deleteEdge(String tenantId, String spaceId, String edgeId, String operatorId) {
        OntologyEdgeEntity entity = edgeRepository.findByIdAndTenantId(edgeId, tenantId)
                .orElseThrow(() -> ApiException.notFound("关系实例不存在"));
        EdgeDto before = toEdgeDto(entity, typeIndex(tenantId, spaceId), instanceTitles(List.of(entity)));
        edgeRepository.delete(entity);
        historyService.record(tenantId, spaceId, "EDGE", edgeId, before.relationDisplayName(), "DELETE",
                before, null, operatorId);
    }

    // ---------- 搜索 ----------

    /**
     * 本体搜索：类型按名称匹配，实例走 searchText 全文，统一打分排序。
     */
    public SearchResponse search(String tenantId, String spaceId, String query, int limit) {
        String keyword = query == null ? "" : query.trim();
        int size = Math.max(1, Math.min(100, limit));
        List<SearchHit> hits = new ArrayList<>();
        Map<String, Integer> kindCounts = new LinkedHashMap<>();

        if (keyword.isEmpty()) {
            return new SearchResponse(keyword, 0, List.of(), kindCounts);
        }

        Map<String, OntologyTypeEntity> types = typeIndex(tenantId, spaceId);
        Map<String, String> groupNames = groupNames(tenantId, spaceId);

        for (OntologyTypeEntity type : types.values()) {
            boolean nameHit = contains(type.getApiName(), keyword) || contains(type.getDisplayName(), keyword);
            if (nameHit) {
                hits.add(new SearchHit(
                        "TYPE",
                        type.getId(),
                        type.getDisplayName(),
                        type.getKind() + " · " + type.getApiName(),
                        type.getApiName(),
                        groupNames.get(type.getGroupId()),
                        1.0));
            }
        }

        List<OntologyInstanceEntity> instances = searchInstances(tenantId, spaceId, keyword, size);
        for (OntologyInstanceEntity instance : instances) {
            OntologyTypeEntity type = types.get(instance.getTypeId());
            double score = 0.9;
            if (instance.getTitle() != null && instance.getTitle().equalsIgnoreCase(keyword)) {
                score = 1.2;
            } else if (instance.getTitle() != null && contains(instance.getTitle(), keyword)) {
                score = 1.05;
            }
            hits.add(new SearchHit(
                    "INSTANCE",
                    instance.getId(),
                    instance.getTitle(),
                    type == null ? instance.getBusinessKey() : type.getDisplayName() + " · " + instance.getBusinessKey(),
                    type == null ? "" : type.getApiName(),
                    type == null ? null : groupNames.get(type.getGroupId()),
                    score));
        }

        hits.sort((a, b) -> Double.compare(b.score(), a.score()));
        List<SearchHit> limited = hits.size() > size ? hits.subList(0, size) : hits;
        for (SearchHit hit : limited) {
            kindCounts.merge(hit.kind(), 1, Integer::sum);
        }
        return new SearchResponse(keyword, hits.size(), List.copyOf(limited), kindCounts);
    }

    // ---------- 内部 ----------

    /**
     * 实例检索：优先走 MySQL 全文索引，索引缺失或方言不支持时自动回退 LIKE。
     *
     * <p>失败只重试一次：把结果记在 {@link #fullTextAvailable} 里，避免每次检索都抛一次异常。</p>
     */
    private List<OntologyInstanceEntity> searchInstances(String tenantId, String spaceId, String keyword,
                                                         int size) {
        Pageable pageable = PageRequest.of(0, size);
        boolean wantFullText = !"like".equals(searchMode) && keyword != null && !keyword.isBlank();
        if (wantFullText && fullTextAvailable.get()) {
            try {
                return instanceRepository.searchFullText(tenantId, spaceId, keyword, pageable);
            } catch (Exception e) {
                fullTextAvailable.set(false);
                log.info("全文索引不可用，回退到 LIKE 检索：{}", e.getMessage());
            }
        }
        return instanceRepository.findByTenantIdAndSpaceIdAndSearchTextContainingIgnoreCase(
                tenantId, spaceId, keyword, pageable).getContent();
    }

    public OntologyInstanceEntity requireInstance(String tenantId, String instanceId) {
        return instanceRepository.findByIdAndTenantId(instanceId, tenantId)
                .orElseThrow(() -> ApiException.notFound("对象实例不存在"));
    }

    public OntologyEdgeEntity requireEdge(String tenantId, String edgeId) {
        return edgeRepository.findByIdAndTenantId(edgeId, tenantId)
                .orElseThrow(() -> ApiException.notFound("关系实例不存在"));
    }

    private void validateProperties(OntologyTypeEntity type, Map<String, Object> properties) {
        TypeDefinition definition = readDefinition(type.getDefinitionJson());
        for (PropertyDef property : definition.propertiesOrEmpty()) {
            if (!Boolean.TRUE.equals(property.required())) {
                continue;
            }
            Object value = properties.get(property.apiName());
            if (value == null || (value instanceof String text && text.isBlank())) {
                throw ApiException.validation("缺少必填属性：" + property.displayName());
            }
        }
    }

    private void validateRelationEndpoints(OntologyTypeEntity relation, OntologyInstanceEntity from,
                                           OntologyInstanceEntity to) {
        TypeDefinition definition = readDefinition(relation.getDefinitionJson());
        var spec = definition.relationSpec();
        if (spec == null) {
            return;
        }
        if (spec.sourceTypeApiName() != null && !spec.sourceTypeApiName().isBlank()) {
            OntologyTypeEntity fromType = typeRepository.findByIdAndTenantId(from.getTypeId(), from.getTenantId())
                    .orElse(null);
            if (fromType != null && !spec.sourceTypeApiName().equals(fromType.getApiName())) {
                throw ApiException.validation("关系起点类型应为 " + spec.sourceTypeApiName());
            }
        }
        if (spec.targetTypeApiName() != null && !spec.targetTypeApiName().isBlank()) {
            OntologyTypeEntity toType = typeRepository.findByIdAndTenantId(to.getTypeId(), to.getTenantId())
                    .orElse(null);
            if (toType != null && !spec.targetTypeApiName().equals(toType.getApiName())) {
                throw ApiException.validation("关系终点类型应为 " + spec.targetTypeApiName());
            }
        }
    }

    private void refreshTypeCount(String tenantId, String spaceId, String typeId) {
        typeRepository.findByIdAndTenantId(typeId, tenantId).ifPresent(type -> {
            type.setInstanceCount((int) instanceRepository.countByTenantIdAndSpaceIdAndTypeId(
                    tenantId, spaceId, typeId));
            type.setUpdatedAt(Instant.now());
            typeRepository.save(type);
        });
    }

    public Map<String, OntologyTypeEntity> typeIndex(String tenantId, String spaceId) {
        Map<String, OntologyTypeEntity> map = new LinkedHashMap<>();
        for (OntologyTypeEntity type : typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId)) {
            map.put(type.getId(), type);
        }
        return map;
    }

    private Map<String, String> groupNames(String tenantId, String spaceId) {
        Map<String, String> map = new LinkedHashMap<>();
        for (OntologyGroupEntity group : groupRepository.findByTenantIdAndSpaceIdOrderBySortOrderAsc(
                tenantId, spaceId)) {
            map.put(group.getId(), group.getName());
        }
        return map;
    }

    private Map<String, String> instanceTitles(List<OntologyEdgeEntity> edges) {
        List<String> ids = new ArrayList<>();
        for (OntologyEdgeEntity edge : edges) {
            ids.add(edge.getFromId());
            ids.add(edge.getToId());
        }
        Map<String, String> titles = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return titles;
        }
        for (OntologyInstanceEntity instance : instanceRepository.findAllById(ids)) {
            titles.put(instance.getId(), instance.getTitle());
        }
        return titles;
    }

    private InstanceDto toDto(OntologyInstanceEntity entity, Map<String, OntologyTypeEntity> types) {
        OntologyTypeEntity type = types.get(entity.getTypeId());
        return new InstanceDto(
                entity.getId(),
                entity.getTypeId(),
                type == null ? "" : type.getApiName(),
                type == null ? "" : type.getDisplayName(),
                entity.getBusinessKey(),
                entity.getTitle(),
                readJson(entity.getPropertiesJson()),
                entity.getSource(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private EdgeDto toEdgeDto(OntologyEdgeEntity entity, Map<String, OntologyTypeEntity> types,
                              Map<String, String> titles) {
        OntologyTypeEntity relation = types.get(entity.getRelationTypeId());
        return new EdgeDto(
                entity.getId(),
                entity.getRelationTypeId(),
                relation == null ? "" : relation.getApiName(),
                relation == null ? "" : relation.getDisplayName(),
                entity.getFromId(),
                titles.getOrDefault(entity.getFromId(), ""),
                entity.getToId(),
                titles.getOrDefault(entity.getToId(), ""),
                readJson(entity.getPropertiesJson()),
                entity.getCreatedAt());
    }

    private String buildSearchText(String title, String businessKey, Map<String, Object> properties) {
        StringBuilder builder = new StringBuilder();
        builder.append(title == null ? "" : title).append(' ');
        builder.append(businessKey == null ? "" : businessKey).append(' ');
        if (properties != null) {
            for (Object value : properties.values()) {
                if (value != null) {
                    builder.append(value).append(' ');
                }
            }
        }
        String text = builder.toString().trim();
        return text.length() > 4000 ? text.substring(0, 4000) : text;
    }

    private boolean contains(String source, String keyword) {
        return source != null && source.toLowerCase().contains(keyword.toLowerCase());
    }

    private String writeJson(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw ApiException.validation("属性内容无法序列化");
        }
    }

    private Map<String, Object> readJson(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }

    private TypeDefinition readDefinition(String json) {
        if (json == null || json.isBlank()) {
            return TypeDefinition.empty();
        }
        try {
            return objectMapper.readValue(json, TypeDefinition.class);
        } catch (Exception e) {
            return TypeDefinition.empty();
        }
    }
}
