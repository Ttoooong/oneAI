package com.oneai.graph;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.CreateTypeRequest;
import com.oneai.contract.graph.GraphDtos.TypeDto;
import com.oneai.contract.graph.GraphDtos.UpdateTypeRequest;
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
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 本体类型：对象类型、关系类型、动作类型、函数的统一管理。
 */
@Service
public class OntologyTypeService {

    public static final String KIND_OBJECT = "OBJECT";
    public static final String KIND_RELATION = "RELATION";
    public static final String KIND_ACTION = "ACTION";
    public static final String KIND_FUNCTION = "FUNCTION";
    /** 业务规则：本体上的约束与推理规则。 */
    public static final String KIND_RULE = "RULE";
    /** 组织职责：组织单元、角色与职责。 */
    public static final String KIND_RESPONSIBILITY = "RESPONSIBILITY";
    /** 流程逻辑：阶段、顺序与责任人。 */
    public static final String KIND_PROCESS = "PROCESS";
    private static final Set<String> KINDS = Set.of(KIND_OBJECT, KIND_RELATION, KIND_ACTION,
            KIND_FUNCTION, KIND_RULE, KIND_RESPONSIBILITY, KIND_PROCESS);

    private final OntologyTypeRepository typeRepository;
    private final OntologyGroupRepository groupRepository;
    private final OntologyInstanceRepository instanceRepository;
    private final OntologyEdgeRepository edgeRepository;
    private final OntologyHistoryService historyService;
    private final GraphIndexer graphIndexer;
    private final OntologyVectorService vectorService;
    private final ObjectMapper objectMapper;

    public OntologyTypeService(OntologyTypeRepository typeRepository,
                               OntologyGroupRepository groupRepository,
                               OntologyInstanceRepository instanceRepository,
                               OntologyEdgeRepository edgeRepository,
                               OntologyHistoryService historyService,
                               GraphIndexer graphIndexer,
                               OntologyVectorService vectorService,
                               ObjectMapper objectMapper) {
        this.typeRepository = typeRepository;
        this.groupRepository = groupRepository;
        this.instanceRepository = instanceRepository;
        this.edgeRepository = edgeRepository;
        this.historyService = historyService;
        this.graphIndexer = graphIndexer;
        this.vectorService = vectorService;
        this.objectMapper = objectMapper;
    }

    public List<TypeDto> list(String tenantId, String spaceId, String kind) {
        List<OntologyTypeEntity> entities;
        if (kind == null || kind.isBlank()) {
            entities = typeRepository.findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId);
        } else {
            entities = typeRepository.findByTenantIdAndSpaceIdAndKindOrderByDisplayNameAsc(
                    tenantId, spaceId, kind.toUpperCase());
        }
        return entities.stream().map(this::toDto).toList();
    }

    public TypeDto get(String tenantId, String typeId) {
        return toDto(require(tenantId, typeId));
    }

    @Transactional
    public TypeDto create(String tenantId, String spaceId, CreateTypeRequest request, String operatorId) {
        String kind = normalizeKind(request.kind());
        String apiName = request.apiName().trim();
        typeRepository.findByTenantIdAndSpaceIdAndApiName(tenantId, spaceId, apiName).ifPresent(existing -> {
            throw ApiException.conflict("类型名已存在：" + apiName);
        });
        if (request.groupId() != null && !request.groupId().isBlank()) {
            groupRepository.findByIdAndTenantId(request.groupId(), tenantId)
                    .orElseThrow(() -> ApiException.notFound("类型组不存在"));
        }

        OntologyTypeEntity entity = new OntologyTypeEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setSpaceId(spaceId);
        entity.setKind(kind);
        entity.setApiName(apiName);
        entity.setDisplayName(request.displayName().trim());
        entity.setDescription(request.description());
        entity.setGroupId(blankToNull(request.groupId()));
        entity.setDefinitionJson(writeDefinition(new TypeDefinition(
                request.properties(),
                request.relationSpec(),
                request.actionSpec(),
                request.functionSpec(),
                request.ruleSpec(),
                request.responsibilitySpec(),
                request.processSpec())));
        entity.setStatus("ACTIVE");
        entity.setInstanceCount(0);
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(entity.getCreatedAt());

        // 关系类型的两端类型必须已存在，避免建出悬空关系定义
        if (KIND_RELATION.equals(kind) && request.relationSpec() != null) {
            validateRelationEndpoints(tenantId, spaceId, request.relationSpec());
        }

        TypeDto dto = toDto(typeRepository.save(entity));
        historyService.record(tenantId, spaceId, "TYPE", entity.getId(), entity.getDisplayName(), "CREATE",
                null, dto, operatorId);
        return dto;
    }

    @Transactional
    public TypeDto update(String tenantId, String spaceId, String typeId, UpdateTypeRequest request,
                          String operatorId) {
        OntologyTypeEntity entity = require(tenantId, typeId);
        TypeDto before = toDto(entity);

        if (request.displayName() != null && !request.displayName().isBlank()) {
            entity.setDisplayName(request.displayName().trim());
        }
        if (request.description() != null) {
            entity.setDescription(request.description());
        }
        if (request.groupId() != null) {
            String groupId = blankToNull(request.groupId());
            if (groupId != null) {
                groupRepository.findByIdAndTenantId(groupId, tenantId)
                        .orElseThrow(() -> ApiException.notFound("类型组不存在"));
            }
            entity.setGroupId(groupId);
        }
        if (request.status() != null && !request.status().isBlank()) {
            entity.setStatus(request.status().toUpperCase());
        }

        TypeDefinition current = readDefinition(entity.getDefinitionJson());
        TypeDefinition merged = new TypeDefinition(
                request.properties() != null ? request.properties() : current.propertiesOrEmpty(),
                request.relationSpec() != null ? request.relationSpec() : current.relationSpec(),
                request.actionSpec() != null ? request.actionSpec() : current.actionSpec(),
                request.functionSpec() != null ? request.functionSpec() : current.functionSpec(),
                request.ruleSpec() != null ? request.ruleSpec() : current.ruleSpec(),
                request.responsibilitySpec() != null ? request.responsibilitySpec() : current.responsibilitySpec(),
                request.processSpec() != null ? request.processSpec() : current.processSpec());
        if (KIND_RELATION.equals(entity.getKind()) && merged.relationSpec() != null) {
            validateRelationEndpoints(tenantId, spaceId, merged.relationSpec());
        }
        entity.setDefinitionJson(writeDefinition(merged));
        entity.setUpdatedAt(Instant.now());

        TypeDto after = toDto(typeRepository.save(entity));
        historyService.record(tenantId, spaceId, "TYPE", entity.getId(), entity.getDisplayName(), "UPDATE",
                before, after, operatorId);
        return after;
    }

    /**
     * 删除类型：对象类型连带删实例与相关边，关系类型连带删边。
     */
    @Transactional
    public void delete(String tenantId, String spaceId, String typeId, String operatorId) {
        OntologyTypeEntity entity = require(tenantId, typeId);
        TypeDto before = toDto(entity);

        if (KIND_RELATION.equals(entity.getKind())) {
            List<OntologyEdgeEntity> edges =
                    edgeRepository.findByTenantIdAndSpaceId(tenantId, spaceId).stream()
                            .filter(e -> typeId.equals(e.getRelationTypeId()))
                            .toList();
            edgeRepository.deleteAll(edges);
            graphIndexer.deleteEdgesOfType(tenantId, spaceId, typeId);
        } else {
            List<OntologyInstanceEntity> instances = instanceRepository
                    .findByTenantIdAndSpaceIdAndTypeIdOrderByUpdatedAtDesc(tenantId, spaceId, typeId);
            for (OntologyInstanceEntity instance : instances) {
                edgeRepository.deleteAll(edgeRepository.findByFromId(
                        tenantId, spaceId, instance.getId()));
                edgeRepository.deleteAll(edgeRepository.findByToId(
                        tenantId, spaceId, instance.getId()));
                graphIndexer.deleteInstance(tenantId, spaceId, instance.getId());
            }
            instanceRepository.deleteAll(instances);
        }

        typeRepository.delete(entity);
        vectorService.invalidate(tenantId, spaceId);
        historyService.record(tenantId, spaceId, "TYPE", typeId, entity.getDisplayName(), "DELETE",
                before, null, operatorId);
    }

    public OntologyTypeEntity require(String tenantId, String typeId) {
        return typeRepository.findByIdAndTenantId(typeId, tenantId)
                .orElseThrow(() -> ApiException.notFound("本体类型不存在"));
    }

    public Optional<OntologyTypeEntity> findByApiName(String tenantId, String spaceId, String apiName) {
        return typeRepository.findByTenantIdAndSpaceIdAndApiName(tenantId, spaceId, apiName);
    }

    public long countByKind(String tenantId, String spaceId, String kind) {
        return typeRepository.countByTenantIdAndSpaceIdAndKind(tenantId, spaceId, kind);
    }

    /**
     * 重算并回填实例计数，供批量导入后刷新统计。
     */
    @Transactional
    public void refreshInstanceCount(String tenantId, String spaceId, String typeId) {
        typeRepository.findByIdAndTenantId(typeId, tenantId).ifPresent(type -> {
            type.setInstanceCount((int) instanceRepository.countByTenantIdAndSpaceIdAndTypeId(
                    tenantId, spaceId, typeId));
            type.setUpdatedAt(Instant.now());
            typeRepository.save(type);
        });
    }

    private void validateRelationEndpoints(String tenantId, String spaceId,
                                           com.oneai.contract.graph.GraphDtos.RelationSpec spec) {
        if (spec.sourceTypeApiName() != null && !spec.sourceTypeApiName().isBlank()) {
            typeRepository.findByTenantIdAndSpaceIdAndApiName(tenantId, spaceId, spec.sourceTypeApiName())
                    .orElseThrow(() -> ApiException.validation("关系起点类型不存在：" + spec.sourceTypeApiName()));
        }
        if (spec.targetTypeApiName() != null && !spec.targetTypeApiName().isBlank()) {
            typeRepository.findByTenantIdAndSpaceIdAndApiName(tenantId, spaceId, spec.targetTypeApiName())
                    .orElseThrow(() -> ApiException.validation("关系终点类型不存在：" + spec.targetTypeApiName()));
        }
    }

    private String normalizeKind(String kind) {
        if (kind == null) {
            throw ApiException.validation("类型种类不能为空");
        }
        String upper = kind.trim().toUpperCase();
        if (!KINDS.contains(upper)) {
            throw ApiException.validation("不支持的类型种类：" + kind);
        }
        return upper;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String writeDefinition(TypeDefinition definition) {
        try {
            return objectMapper.writeValueAsString(definition);
        } catch (Exception e) {
            throw ApiException.validation("类型定义无法序列化");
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

    public TypeDto toDto(OntologyTypeEntity entity) {
        TypeDefinition definition = readDefinition(entity.getDefinitionJson());
        String groupName = null;
        if (entity.getGroupId() != null) {
            groupName = groupRepository.findByIdAndTenantId(entity.getGroupId(), entity.getTenantId())
                    .map(OntologyGroupEntity::getName)
                    .orElse(null);
        }
        return new TypeDto(
                entity.getId(),
                entity.getKind(),
                entity.getApiName(),
                entity.getDisplayName(),
                entity.getDescription(),
                entity.getGroupId(),
                groupName,
                entity.getStatus(),
                entity.getInstanceCount(),
                definition.propertiesOrEmpty(),
                definition.relationSpec(),
                definition.actionSpec(),
                definition.functionSpec(),
                definition.ruleSpec(),
                definition.responsibilitySpec(),
                definition.processSpec(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    /**
     * 类型 apiName -> 展示名映射，供实例/关系列表补全展示字段。
     */
    public java.util.Map<String, OntologyTypeEntity> typeIndex(String tenantId, String spaceId) {
        return typeRepository.findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId)
                .stream()
                .collect(Collectors.toMap(OntologyTypeEntity::getId, t -> t, (a, b) -> a));
    }
}
