package com.oneai.graph;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.CreateGroupRequest;
import com.oneai.contract.graph.GraphDtos.CreatePackageRequest;
import com.oneai.contract.graph.GraphDtos.CreateTypeRequest;
import com.oneai.contract.graph.GraphDtos.PackageDiffDto;
import com.oneai.contract.graph.GraphDtos.PackageDto;
import com.oneai.contract.graph.GraphDtos.RestoreResult;
import com.oneai.contract.graph.GraphDtos.TypeDiff;
import com.oneai.contract.graph.GraphDtos.UpdateTypeRequest;
import com.oneai.dal.entity.OntologyGroupEntity;
import com.oneai.dal.entity.OntologyPackageEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyGroupRepository;
import com.oneai.dal.repo.OntologyPackageRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import com.oneai.graph.model.TypeDefinition;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 定义包：把当前空间的类型与组打成一个可评审、可发布的快照，并支持差异对比与回滚。
 */
@Service
public class OntologyPackageService {

    private final OntologyPackageRepository packageRepository;
    private final OntologyTypeRepository typeRepository;
    private final OntologyGroupRepository groupRepository;
    private final OntologyHistoryService historyService;
    private final OntologyTypeService typeService;
    private final OntologyGroupService groupService;
    private final ObjectMapper objectMapper;

    public OntologyPackageService(OntologyPackageRepository packageRepository,
                                  OntologyTypeRepository typeRepository,
                                  OntologyGroupRepository groupRepository,
                                  OntologyHistoryService historyService,
                                  OntologyTypeService typeService,
                                  OntologyGroupService groupService,
                                  ObjectMapper objectMapper) {
        this.packageRepository = packageRepository;
        this.typeRepository = typeRepository;
        this.groupRepository = groupRepository;
        this.historyService = historyService;
        this.typeService = typeService;
        this.groupService = groupService;
        this.objectMapper = objectMapper;
    }

    public List<PackageDto> list(String tenantId, String spaceId) {
        return packageRepository.findByTenantIdAndSpaceIdOrderByCreatedAtDesc(tenantId, spaceId)
                .stream()
                .map(this::toDto)
                .toList();
    }

    /**
     * 生成快照：把类型与组的当前形态序列化进内容字段。
     */
    @Transactional
    public PackageDto create(String tenantId, String spaceId, CreatePackageRequest request, String operatorId) {
        List<OntologyTypeEntity> types = typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId);
        if (types.isEmpty()) {
            throw ApiException.validation("当前空间还没有类型，无法生成定义包");
        }
        List<OntologyGroupEntity> groups =
                groupRepository.findByTenantIdAndSpaceIdOrderBySortOrderAsc(tenantId, spaceId);

        Map<String, String> groupKeyById = new LinkedHashMap<>();
        for (OntologyGroupEntity group : groups) {
            groupKeyById.put(group.getId(), group.getGroupKey());
        }
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("types", types.stream().map(type -> typeSnapshot(type, groupKeyById)).toList());
        content.put("groups", groups.stream().map(this::groupSnapshot).toList());

        OntologyPackageEntity entity = new OntologyPackageEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setSpaceId(spaceId);
        entity.setName(request.name().trim());
        entity.setVersion(request.version() == null || request.version().isBlank()
                ? "v1" : request.version().trim());
        entity.setContentJson(writeJson(content));
        entity.setStatus("DRAFT");
        entity.setTypeCount(types.size());
        entity.setGroupCount(groups.size());
        entity.setCreatedAt(Instant.now());
        packageRepository.save(entity);

        historyService.record(tenantId, spaceId, "PACKAGE", entity.getId(), entity.getName(), "CREATE",
                null, toDto(entity), operatorId);
        return toDto(entity);
    }

    @Transactional
    public PackageDto publish(String tenantId, String spaceId, String packageId, String operatorId) {
        OntologyPackageEntity entity = require(tenantId, packageId);
        entity.setStatus("PUBLISHED");
        entity.setPublishedAt(Instant.now());
        packageRepository.save(entity);
        historyService.record(tenantId, spaceId, "PACKAGE", entity.getId(), entity.getName(), "PUBLISH",
                null, toDto(entity), operatorId);
        return toDto(entity);
    }

    /**
     * 与当前空间比对：给出新增 / 删除 / 变更的类型，供发布前评审。
     */
    public PackageDiffDto diff(String tenantId, String spaceId, String packageId) {
        OntologyPackageEntity entity = require(tenantId, packageId);
        Map<String, Map<String, Object>> snapshot = snapshotTypes(entity);
        Map<String, OntologyTypeEntity> current = new LinkedHashMap<>();
        for (OntologyTypeEntity type : typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId)) {
            current.put(type.getApiName(), type);
        }

        List<TypeDiff> added = new ArrayList<>();
        List<TypeDiff> removed = new ArrayList<>();
        List<TypeDiff> changed = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> entry : snapshot.entrySet()) {
            String apiName = entry.getKey();
            Map<String, Object> item = entry.getValue();
            OntologyTypeEntity existing = current.get(apiName);
            if (existing == null) {
                added.add(new TypeDiff(apiName, str(item.get("displayName")), str(item.get("kind")),
                        List.of("快照中存在，当前空间没有")));
                continue;
            }
            List<String> changes = diffFields(item, existing);
            if (!changes.isEmpty()) {
                changed.add(new TypeDiff(apiName, str(item.get("displayName")), str(item.get("kind")), changes));
            }
        }
        for (OntologyTypeEntity type : current.values()) {
            if (!snapshot.containsKey(type.getApiName())) {
                removed.add(new TypeDiff(type.getApiName(), type.getDisplayName(), type.getKind(),
                        List.of("当前空间存在，快照中没有")));
            }
        }
        boolean identical = added.isEmpty() && removed.isEmpty() && changed.isEmpty();
        return new PackageDiffDto(entity.getId(), entity.getName(), entity.getVersion(),
                added, removed, changed, identical);
    }

    /**
     * 回滚到该定义包：缺少的类型新建，已有的类型覆盖更新。
     *
     * <p>只还原模型（类型与类型组），不动实例数据——实例属于业务数据，不能跟着模型版本回退。</p>
     */
    @Transactional
    public RestoreResult restore(String tenantId, String spaceId, String packageId, String operatorId) {
        OntologyPackageEntity entity = require(tenantId, packageId);
        Map<String, Object> content = readMap(entity.getContentJson());
        List<Map<String, Object>> groups = asMapList(content.get("groups"));
        List<Map<String, Object>> types = asMapList(content.get("types"));
        if (types.isEmpty()) {
            throw ApiException.validation("定义包内容为空，无法回滚");
        }

        Map<String, String> groupIdByKey = new LinkedHashMap<>();
        for (OntologyGroupEntity group : groupRepository
                .findByTenantIdAndSpaceIdOrderBySortOrderAsc(tenantId, spaceId)) {
            groupIdByKey.put(group.getGroupKey(), group.getId());
        }
        int createdGroups = 0;
        for (Map<String, Object> item : groups) {
            String groupKey = str(item.get("groupKey"));
            if (groupKey == null || groupKey.isBlank() || groupIdByKey.containsKey(groupKey)) {
                continue;
            }
            var dto = groupService.create(tenantId, spaceId, new CreateGroupRequest(
                    groupKey,
                    str(item.get("name")) == null ? groupKey : str(item.get("name")),
                    str(item.get("description")),
                    intOrNull(item.get("sortOrder"))), operatorId);
            groupIdByKey.put(groupKey, dto.id());
            createdGroups++;
        }

        int created = 0;
        int updated = 0;
        int skipped = 0;
        for (Map<String, Object> item : types) {
            String apiName = str(item.get("apiName"));
            String kind = str(item.get("kind"));
            if (apiName == null || apiName.isBlank() || kind == null || kind.isBlank()) {
                skipped++;
                continue;
            }
            OntologyTypeEntity existing = typeRepository
                    .findByTenantIdAndSpaceIdAndApiName(tenantId, spaceId, apiName).orElse(null);
            String groupId;
            if (item.containsKey("groupKey")) {
                groupId = groupIdByKey.get(str(item.get("groupKey")));
            } else {
                // 老版本定义包没有 groupKey，保留当前绑定的类型组，避免回滚把分组清空
                groupId = existing == null ? null : existing.getGroupId();
            }
            TypeDefinition definition = toDefinition(item.get("definition"));
            try {
                if (existing == null) {
                    typeService.create(tenantId, spaceId, new CreateTypeRequest(
                            kind,
                            apiName,
                            str(item.get("displayName")) == null ? apiName : str(item.get("displayName")),
                            str(item.get("description")),
                            groupId,
                            definition.propertiesOrEmpty(),
                            definition.relationSpec(),
                            definition.actionSpec(),
                            definition.functionSpec(),
                            definition.ruleSpec(),
                            definition.responsibilitySpec(),
                            definition.processSpec()), operatorId);
                    created++;
                } else {
                    if (!kind.equals(existing.getKind())) {
                        // apiName 相同但种类不同，覆盖会破坏引用关系，跳过
                        skipped++;
                        continue;
                    }
                    typeService.update(tenantId, spaceId, existing.getId(), new UpdateTypeRequest(
                            str(item.get("displayName")),
                            str(item.get("description")),
                            groupId,
                            str(item.get("status")),
                            definition.propertiesOrEmpty(),
                            definition.relationSpec(),
                            definition.actionSpec(),
                            definition.functionSpec(),
                            definition.ruleSpec(),
                            definition.responsibilitySpec(),
                            definition.processSpec()), operatorId);
                    updated++;
                }
            } catch (ApiException e) {
                // 单个类型失败（如关系端点缺失）不阻断整包回滚
                skipped++;
            }
        }

        String message = "回滚完成：新建类型 " + created + "、更新 " + updated + "、跳过 " + skipped
                + "，新建类型组 " + createdGroups;
        historyService.record(tenantId, spaceId, "PACKAGE", packageId, entity.getName(), "RESTORE",
                null, message, operatorId);
        return new RestoreResult("PACKAGE", packageId, "RESTORE", message);
    }

    @Transactional
    public void delete(String tenantId, String packageId) {
        OntologyPackageEntity entity = require(tenantId, packageId);
        packageRepository.delete(entity);
    }

    public OntologyPackageEntity require(String tenantId, String packageId) {
        return packageRepository.findByIdAndTenantId(packageId, tenantId)
                .orElseThrow(() -> ApiException.notFound("定义包不存在"));
    }

    // ---------- 内部 ----------

    private Map<String, Map<String, Object>> snapshotTypes(OntologyPackageEntity entity) {
        Map<String, Object> content = readMap(entity.getContentJson());
        Map<String, Map<String, Object>> snapshot = new LinkedHashMap<>();
        for (Map<String, Object> item : asMapList(content.get("types"))) {
            String apiName = str(item.get("apiName"));
            if (apiName != null && !apiName.isBlank()) {
                snapshot.put(apiName, item);
            }
        }
        return snapshot;
    }

    private List<String> diffFields(Map<String, Object> snapshot, OntologyTypeEntity current) {
        List<String> changes = new ArrayList<>();
        if (!eq(str(snapshot.get("displayName")), current.getDisplayName())) {
            changes.add("展示名");
        }
        if (!eq(str(snapshot.get("description")), current.getDescription())) {
            changes.add("描述");
        }
        if (!eq(str(snapshot.get("status")), current.getStatus())) {
            changes.add("状态");
        }
        if (!eq(str(snapshot.get("kind")), current.getKind())) {
            changes.add("类型种类");
        }
        if (!jsonEquals(str(snapshot.get("definition")), current.getDefinitionJson())) {
            changes.add("定义");
        }
        return changes;
    }

    private boolean eq(String left, String right) {
        String a = left == null ? "" : left;
        String b = right == null ? "" : right;
        return a.equals(b);
    }

    /** JSON 语义比较：忽略字段顺序与空白差异。 */
    private boolean jsonEquals(String left, String right) {
        boolean leftBlank = left == null || left.isBlank();
        boolean rightBlank = right == null || right.isBlank();
        if (leftBlank || rightBlank) {
            return leftBlank && rightBlank;
        }
        try {
            JsonNode a = objectMapper.readTree(left);
            JsonNode b = objectMapper.readTree(right);
            return a.equals(b);
        } catch (Exception e) {
            return left.equals(right);
        }
    }

    /** 快照里的 definition 可能被序列化成 JSON 字符串，也可能是嵌套对象。 */
    private TypeDefinition toDefinition(Object raw) {
        if (raw == null) {
            return TypeDefinition.empty();
        }
        Object value = raw;
        if (raw instanceof String text) {
            if (text.isBlank()) {
                return TypeDefinition.empty();
            }
            try {
                value = objectMapper.readValue(text, new TypeReference<Map<String, Object>>() {
                });
            } catch (Exception e) {
                return TypeDefinition.empty();
            }
        }
        try {
            return objectMapper.convertValue(value, TypeDefinition.class);
        } catch (Exception e) {
            return TypeDefinition.empty();
        }
    }

    private Map<String, Object> readMap(String json) {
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

    private String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private Integer intOrNull(Object value) {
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

    private Map<String, Object> typeSnapshot(OntologyTypeEntity type, Map<String, String> groupKeyById) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("apiName", type.getApiName());
        map.put("displayName", type.getDisplayName());
        map.put("kind", type.getKind());
        map.put("description", type.getDescription());
        map.put("groupId", type.getGroupId());
        // 同时记录 groupKey：包要能跨环境还原，数据库主键不可移植
        map.put("groupKey", type.getGroupId() == null ? null : groupKeyById.get(type.getGroupId()));
        map.put("status", type.getStatus());
        map.put("definition", type.getDefinitionJson());
        return map;
    }

    private Map<String, Object> groupSnapshot(OntologyGroupEntity group) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("groupKey", group.getGroupKey());
        map.put("name", group.getName());
        map.put("description", group.getDescription());
        map.put("sortOrder", group.getSortOrder());
        return map;
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw ApiException.validation("定义包内容无法序列化");
        }
    }

    private PackageDto toDto(OntologyPackageEntity entity) {
        return new PackageDto(
                entity.getId(),
                entity.getName(),
                entity.getVersion(),
                entity.getStatus(),
                entity.getTypeCount(),
                entity.getGroupCount(),
                entity.getCreatedAt(),
                entity.getPublishedAt());
    }
}
