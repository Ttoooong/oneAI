package com.oneai.graph;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.ActionSpec;
import com.oneai.contract.graph.GraphDtos.CreateGroupRequest;
import com.oneai.contract.graph.GraphDtos.CreateInstanceRequest;
import com.oneai.contract.graph.GraphDtos.CreateTypeRequest;
import com.oneai.contract.graph.GraphDtos.CreateEdgeRequest;
import com.oneai.contract.graph.GraphDtos.ExportBundle;
import com.oneai.contract.graph.GraphDtos.FunctionSpec;
import com.oneai.contract.graph.GraphDtos.ImportResult;
import com.oneai.contract.graph.GraphDtos.ProcessSpec;
import com.oneai.contract.graph.GraphDtos.PropertyDef;
import com.oneai.contract.graph.GraphDtos.RelationSpec;
import com.oneai.contract.graph.GraphDtos.ResponsibilitySpec;
import com.oneai.contract.graph.GraphDtos.RuleSpec;
import com.oneai.contract.graph.GraphDtos.UpdateTypeRequest;
import com.oneai.dal.entity.OntologyEdgeEntity;
import com.oneai.dal.entity.OntologyGroupEntity;
import com.oneai.dal.entity.OntologyInstanceEntity;
import com.oneai.dal.entity.OntologyMappingEntity;
import com.oneai.dal.entity.OntologySpaceEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyEdgeRepository;
import com.oneai.dal.repo.OntologyGroupRepository;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyMappingRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import com.oneai.graph.model.TypeDefinition;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 本体模型导入导出：把整个空间导成可读 JSON，或从 JSON 还原。
 *
 * <p>导出的不是数据库快照，而是"模型语言"：类型用 apiName 引用、组用 groupKey 引用、
 * 实例用 (类型 apiName, 业务主键) 定位。这样同一份文件可以导入到另一个空间、另一个租户，
 * 也可以进 Git 做版本管理。</p>
 */
@Service
public class OntologyTransferService {

    private static final Logger log = LoggerFactory.getLogger(OntologyTransferService.class);

    public static final String FORMAT = "oneai-ontology-v1";

    private final OntologySpaceService spaceService;
    private final OntologyGroupService groupService;
    private final OntologyTypeService typeService;
    private final OntologyInstanceService instanceService;
    private final OntologyGroupRepository groupRepository;
    private final OntologyTypeRepository typeRepository;
    private final OntologyInstanceRepository instanceRepository;
    private final OntologyEdgeRepository edgeRepository;
    private final OntologyMappingRepository mappingRepository;
    private final ObjectMapper objectMapper;

    public OntologyTransferService(OntologySpaceService spaceService,
                                   OntologyGroupService groupService,
                                   OntologyTypeService typeService,
                                   OntologyInstanceService instanceService,
                                   OntologyGroupRepository groupRepository,
                                   OntologyTypeRepository typeRepository,
                                   OntologyInstanceRepository instanceRepository,
                                   OntologyEdgeRepository edgeRepository,
                                   OntologyMappingRepository mappingRepository,
                                   ObjectMapper objectMapper) {
        this.spaceService = spaceService;
        this.groupService = groupService;
        this.typeService = typeService;
        this.instanceService = instanceService;
        this.groupRepository = groupRepository;
        this.typeRepository = typeRepository;
        this.instanceRepository = instanceRepository;
        this.edgeRepository = edgeRepository;
        this.mappingRepository = mappingRepository;
        this.objectMapper = objectMapper;
    }

    // ---------- 导出 ----------

    public ExportBundle export(String tenantId, String spaceId) {
        OntologySpaceEntity space = spaceService.require(tenantId, spaceId);
        List<OntologyGroupEntity> groups = groupRepository
                .findByTenantIdAndSpaceIdOrderBySortOrderAsc(tenantId, spaceId);
        List<OntologyTypeEntity> types = typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId);
        List<OntologyInstanceEntity> instances = instanceRepository
                .findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId);
        List<OntologyEdgeEntity> edges = edgeRepository.findByTenantIdAndSpaceId(tenantId, spaceId);

        Map<String, String> groupKeyById = new LinkedHashMap<>();
        List<Map<String, Object>> groupPayload = new ArrayList<>();
        for (OntologyGroupEntity group : groups) {
            groupKeyById.put(group.getId(), group.getGroupKey());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("groupKey", group.getGroupKey());
            item.put("name", group.getName());
            item.put("description", group.getDescription());
            item.put("sortOrder", group.getSortOrder());
            groupPayload.add(item);
        }

        Map<String, OntologyTypeEntity> typeById = new LinkedHashMap<>();
        List<Map<String, Object>> typePayload = new ArrayList<>();
        for (OntologyTypeEntity type : types) {
            typeById.put(type.getId(), type);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("kind", type.getKind());
            item.put("apiName", type.getApiName());
            item.put("displayName", type.getDisplayName());
            item.put("description", type.getDescription());
            item.put("groupKey", type.getGroupId() == null ? null : groupKeyById.get(type.getGroupId()));
            item.put("status", type.getStatus());
            item.put("definition", readDefinitionMap(type.getDefinitionJson()));
            typePayload.add(item);
        }

        Map<String, OntologyInstanceEntity> instanceById = new LinkedHashMap<>();
        List<Map<String, Object>> instancePayload = new ArrayList<>();
        for (OntologyInstanceEntity instance : instances) {
            instanceById.put(instance.getId(), instance);
            OntologyTypeEntity type = typeById.get(instance.getTypeId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("typeApiName", type == null ? "" : type.getApiName());
            item.put("businessKey", instance.getBusinessKey());
            item.put("title", instance.getTitle());
            item.put("properties", readProperties(instance.getPropertiesJson()));
            instancePayload.add(item);
        }

        List<Map<String, Object>> edgePayload = new ArrayList<>();
        for (OntologyEdgeEntity edge : edges) {
            OntologyTypeEntity relation = typeById.get(edge.getRelationTypeId());
            OntologyInstanceEntity from = instanceById.get(edge.getFromId());
            OntologyInstanceEntity to = instanceById.get(edge.getToId());
            if (relation == null || from == null || to == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("relationApiName", relation.getApiName());
            item.put("from", reference(typeById.get(from.getTypeId()), from));
            item.put("to", reference(typeById.get(to.getTypeId()), to));
            item.put("properties", readProperties(edge.getPropertiesJson()));
            edgePayload.add(item);
        }

        List<Map<String, Object>> mappingPayload = new ArrayList<>();
        for (OntologyMappingEntity mapping : mappingRepository
                .findByTenantIdAndSpaceIdOrderByCreatedAtDesc(tenantId, spaceId)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", mapping.getName());
            item.put("sourceKind", mapping.getSourceKind());
            item.put("rules", readProperties(mapping.getRulesJson()));
            mappingPayload.add(item);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("format", FORMAT);
        payload.put("space", Map.of(
                "spaceKey", space.getSpaceKey(),
                "name", space.getName(),
                "description", space.getDescription() == null ? "" : space.getDescription(),
                "icon", space.getIcon() == null ? "" : space.getIcon()));
        payload.put("groups", groupPayload);
        payload.put("types", typePayload);
        payload.put("instances", instancePayload);
        payload.put("edges", edgePayload);
        payload.put("mappings", mappingPayload);

        return new ExportBundle(FORMAT, space.getSpaceKey(), space.getName(), Instant.now(),
                groupPayload.size(), typePayload.size(), instancePayload.size(), edgePayload.size(), payload);
    }

    private Map<String, Object> reference(OntologyTypeEntity type, OntologyInstanceEntity instance) {
        Map<String, Object> ref = new LinkedHashMap<>();
        ref.put("typeApiName", type == null ? "" : type.getApiName());
        ref.put("businessKey", instance.getBusinessKey());
        return ref;
    }

    // ---------- 导入 ----------

    public ImportResult importBundle(String tenantId, String spaceId, Map<String, Object> bundle,
                                     boolean overwrite) {
        Map<String, Object> payload = unwrap(bundle);
        List<String> warnings = new ArrayList<>();

        int groupCount = 0;
        Map<String, String> groupIdByKey = new LinkedHashMap<>();
        for (OntologyGroupEntity group : groupRepository
                .findByTenantIdAndSpaceIdOrderBySortOrderAsc(tenantId, spaceId)) {
            groupIdByKey.put(group.getGroupKey(), group.getId());
        }
        for (Map<String, Object> item : asMapList(payload.get("groups"))) {
            String groupKey = asString(item.get("groupKey"));
            if (groupKey == null || groupKey.isBlank() || groupIdByKey.containsKey(groupKey)) {
                continue;
            }
            try {
                var created = groupService.create(tenantId, spaceId, new CreateGroupRequest(
                        groupKey,
                        asString(item.get("name")) == null ? groupKey : asString(item.get("name")),
                        asString(item.get("description")),
                        asInt(item.get("sortOrder"))), null);
                groupIdByKey.put(groupKey, created.id());
                groupCount++;
            } catch (Exception e) {
                warnings.add("类型组「" + groupKey + "」导入失败：" + e.getMessage());
            }
        }

        int typeCount = 0;
        int skipped = 0;
        for (Map<String, Object> item : asMapList(payload.get("types"))) {
            String apiName = asString(item.get("apiName"));
            String kind = asString(item.get("kind"));
            if (apiName == null || apiName.isBlank() || kind == null || kind.isBlank()) {
                skipped++;
                continue;
            }
            String groupId = groupIdByKey.get(asString(item.get("groupKey")));
            TypeDefinition definition = toDefinition(asMap(item.get("definition")));
            OntologyTypeEntity existing = typeRepository
                    .findByTenantIdAndSpaceIdAndApiName(tenantId, spaceId, apiName).orElse(null);
            try {
                if (existing != null) {
                    if (!overwrite) {
                        skipped++;
                        continue;
                    }
                    typeService.update(tenantId, spaceId, existing.getId(), new UpdateTypeRequest(
                            asString(item.get("displayName")),
                            asString(item.get("description")),
                            groupId,
                            asString(item.get("status")),
                            definition.propertiesOrEmpty(),
                            definition.relationSpec(),
                            definition.actionSpec(),
                            definition.functionSpec(),
                            definition.ruleSpec(),
                            definition.responsibilitySpec(),
                            definition.processSpec()), null);
                } else {
                    typeService.create(tenantId, spaceId, new CreateTypeRequest(
                            kind,
                            apiName,
                            asString(item.get("displayName")) == null ? apiName : asString(item.get("displayName")),
                            asString(item.get("description")),
                            groupId,
                            definition.propertiesOrEmpty(),
                            definition.relationSpec(),
                            definition.actionSpec(),
                            definition.functionSpec(),
                            definition.ruleSpec(),
                            definition.responsibilitySpec(),
                            definition.processSpec()), null);
                }
                typeCount++;
            } catch (Exception e) {
                warnings.add("类型「" + apiName + "」导入失败：" + e.getMessage());
            }
        }

        Map<String, OntologyTypeEntity> typesByApi = new LinkedHashMap<>();
        for (OntologyTypeEntity type : typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId)) {
            typesByApi.put(type.getApiName(), type);
        }

        int instanceCount = 0;
        // (类型 apiName, 业务主键) -> 实例 ID，供关系连线
        Map<String, String> instanceIndex = new LinkedHashMap<>();
        for (OntologyInstanceEntity instance : instanceRepository
                .findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId)) {
            OntologyTypeEntity type = null;
            for (OntologyTypeEntity candidate : typesByApi.values()) {
                if (candidate.getId().equals(instance.getTypeId())) {
                    type = candidate;
                    break;
                }
            }
            if (type != null) {
                instanceIndex.put(type.getApiName() + "::" + instance.getBusinessKey(), instance.getId());
            }
        }

        for (Map<String, Object> item : asMapList(payload.get("instances"))) {
            String typeApiName = asString(item.get("typeApiName"));
            String businessKey = asString(item.get("businessKey"));
            OntologyTypeEntity type = typesByApi.get(typeApiName);
            if (type == null || businessKey == null || businessKey.isBlank()) {
                skipped++;
                continue;
            }
            String indexKey = typeApiName + "::" + businessKey;
            if (instanceIndex.containsKey(indexKey)) {
                skipped++;
                continue;
            }
            try {
                var created = instanceService.createInstance(tenantId, spaceId, new CreateInstanceRequest(
                        type.getId(),
                        businessKey,
                        asString(item.get("title")) == null ? businessKey : asString(item.get("title")),
                        asMap(item.get("properties"))), null);
                instanceIndex.put(indexKey, created.id());
                instanceCount++;
            } catch (Exception e) {
                warnings.add("实例「" + businessKey + "」导入失败：" + e.getMessage());
            }
        }

        int edgeCount = 0;
        for (Map<String, Object> item : asMapList(payload.get("edges"))) {
            OntologyTypeEntity relation = typesByApi.get(asString(item.get("relationApiName")));
            String fromId = resolveInstance(instanceIndex, asMap(item.get("from")));
            String toId = resolveInstance(instanceIndex, asMap(item.get("to")));
            if (relation == null || fromId == null || toId == null) {
                skipped++;
                continue;
            }
            try {
                instanceService.createEdge(tenantId, spaceId,
                        new CreateEdgeRequest(relation.getId(), fromId, toId, asMap(item.get("properties"))), null);
                edgeCount++;
            } catch (Exception e) {
                warnings.add("关系「" + relation.getApiName() + "」导入失败：" + e.getMessage());
            }
        }

        for (Map<String, Object> item : asMapList(payload.get("mappings"))) {
            String name = asString(item.get("name"));
            if (name == null || name.isBlank()) {
                continue;
            }
            OntologyMappingEntity entity = new OntologyMappingEntity();
            entity.setId(java.util.UUID.randomUUID().toString());
            entity.setTenantId(tenantId);
            entity.setSpaceId(spaceId);
            entity.setName(name);
            entity.setSourceKind(asString(item.get("sourceKind")) == null
                    ? "TEXT" : asString(item.get("sourceKind")));
            entity.setRulesJson(writeJson(asMap(item.get("rules"))));
            entity.setStatus("IDLE");
            entity.setCreatedAt(Instant.now());
            entity.setUpdatedAt(entity.getCreatedAt());
            mappingRepository.save(entity);
        }

        log.info("本体导入完成 space={} 组={} 类型={} 实例={} 关系={}", spaceId,
                groupCount, typeCount, instanceCount, edgeCount);
        return new ImportResult(groupCount, typeCount, instanceCount, edgeCount, skipped, warnings);
    }

    // ---------- 内部 ----------

    /** 兼容直接传整个导出结果（含 format/space 等外层字段）。 */
    private Map<String, Object> unwrap(Map<String, Object> bundle) {
        if (bundle == null) {
            throw ApiException.validation("导入内容为空");
        }
        if (bundle.containsKey("payload") && bundle.get("payload") instanceof Map<?, ?> nested) {
            @SuppressWarnings("unchecked")
            Map<String, Object> payload = (Map<String, Object>) nested;
            return payload;
        }
        String format = asString(bundle.get("format"));
        if (format != null && !format.isBlank() && !FORMAT.equals(format)) {
            throw ApiException.validation("不支持的导入格式：" + format);
        }
        if (!bundle.containsKey("types")) {
            throw ApiException.validation("导入内容缺少 types 字段");
        }
        return bundle;
    }

    private String resolveInstance(Map<String, String> index, Map<String, Object> ref) {
        String typeApiName = asString(ref.get("typeApiName"));
        String businessKey = asString(ref.get("businessKey"));
        if (typeApiName == null || businessKey == null) {
            return null;
        }
        return index.get(typeApiName + "::" + businessKey);
    }

    private TypeDefinition toDefinition(Map<String, Object> definition) {
        if (definition.isEmpty()) {
            return TypeDefinition.empty();
        }
        return new TypeDefinition(
                toList(definition.get("properties"), new TypeReference<List<PropertyDef>>() {
                }),
                toObject(definition.get("relationSpec"), RelationSpec.class),
                toObject(definition.get("actionSpec"), ActionSpec.class),
                toObject(definition.get("functionSpec"), FunctionSpec.class),
                toObject(definition.get("ruleSpec"), RuleSpec.class),
                toObject(definition.get("responsibilitySpec"), ResponsibilitySpec.class),
                toObject(definition.get("processSpec"), ProcessSpec.class));
    }

    private Map<String, Object> readDefinitionMap(String json) {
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

    private Map<String, Object> readProperties(String json) {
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

    private String writeJson(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    private <T> T toObject(Object value, Class<T> type) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.convertValue(value, type);
        } catch (Exception e) {
            return null;
        }
    }

    private <T> List<T> toList(Object value, TypeReference<List<T>> type) {
        if (value == null) {
            return List.of();
        }
        try {
            return objectMapper.convertValue(value, type);
        } catch (Exception e) {
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asMapList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                result.add((Map<String, Object>) map);
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private Integer asInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
