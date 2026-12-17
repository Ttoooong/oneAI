package com.oneai.graph;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.CreateEdgeRequest;
import com.oneai.contract.graph.GraphDtos.CreateInstanceRequest;
import com.oneai.contract.graph.GraphDtos.EdgeDto;
import com.oneai.contract.graph.GraphDtos.InstanceDto;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 本体数据：对象实例、关系实例与本体搜索。
 */
@Service
public class OntologyInstanceService {

    private final OntologyInstanceRepository instanceRepository;
    private final OntologyEdgeRepository edgeRepository;
    private final OntologyTypeRepository typeRepository;
    private final OntologyGroupRepository groupRepository;
    private final OntologyHistoryService historyService;
    private final GraphIndexer graphIndexer;
    private final OntologyVectorService vectorService;
    private final OntologyRuleService ruleService;
    private final ObjectMapper objectMapper;

    public OntologyInstanceService(OntologyInstanceRepository instanceRepository,
                                   OntologyEdgeRepository edgeRepository,
                                   OntologyTypeRepository typeRepository,
                                   OntologyGroupRepository groupRepository,
                                   OntologyHistoryService historyService,
                                   GraphIndexer graphIndexer,
                                   OntologyVectorService vectorService,
                                   OntologyRuleService ruleService,
                                   ObjectMapper objectMapper) {
        this.instanceRepository = instanceRepository;
        this.edgeRepository = edgeRepository;
        this.typeRepository = typeRepository;
        this.groupRepository = groupRepository;
        this.historyService = historyService;
        this.graphIndexer = graphIndexer;
        this.vectorService = vectorService;
        this.ruleService = ruleService;
        this.objectMapper = objectMapper;
    }

    // ---------- 实例 ----------

    public List<InstanceDto> listInstances(String tenantId, String spaceId, String typeId) {
        Map<String, OntologyTypeEntity> types = typeIndex(tenantId, spaceId);
        List<OntologyInstanceEntity> entities = (typeId == null || typeId.isBlank())
                ? instanceRepository.findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId)
                : instanceRepository.findByTenantIdAndSpaceIdAndTypeIdOrderByUpdatedAtDesc(tenantId, spaceId, typeId);
        return entities.stream().map(e -> toDto(e, types)).toList();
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

        List<OntologyInstanceEntity> instances = instanceRepository
                .findByTenantIdAndSpaceIdAndSearchTextContainingIgnoreCase(
                        tenantId, spaceId, keyword, PageRequest.of(0, size));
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
