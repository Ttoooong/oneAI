package com.oneai.graph;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.CreatePackageRequest;
import com.oneai.contract.graph.GraphDtos.PackageDto;
import com.oneai.dal.entity.OntologyGroupEntity;
import com.oneai.dal.entity.OntologyPackageEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyGroupRepository;
import com.oneai.dal.repo.OntologyPackageRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 定义包：把当前空间的类型与组打成一个可评审、可发布的快照。
 */
@Service
public class OntologyPackageService {

    private final OntologyPackageRepository packageRepository;
    private final OntologyTypeRepository typeRepository;
    private final OntologyGroupRepository groupRepository;
    private final OntologyHistoryService historyService;
    private final ObjectMapper objectMapper;

    public OntologyPackageService(OntologyPackageRepository packageRepository,
                                  OntologyTypeRepository typeRepository,
                                  OntologyGroupRepository groupRepository,
                                  OntologyHistoryService historyService,
                                  ObjectMapper objectMapper) {
        this.packageRepository = packageRepository;
        this.typeRepository = typeRepository;
        this.groupRepository = groupRepository;
        this.historyService = historyService;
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

        Map<String, Object> content = new LinkedHashMap<>();
        content.put("types", types.stream().map(this::typeSnapshot).toList());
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

    @Transactional
    public void delete(String tenantId, String packageId) {
        OntologyPackageEntity entity = require(tenantId, packageId);
        packageRepository.delete(entity);
    }

    public OntologyPackageEntity require(String tenantId, String packageId) {
        return packageRepository.findByIdAndTenantId(packageId, tenantId)
                .orElseThrow(() -> ApiException.notFound("定义包不存在"));
    }

    private Map<String, Object> typeSnapshot(OntologyTypeEntity type) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("apiName", type.getApiName());
        map.put("displayName", type.getDisplayName());
        map.put("kind", type.getKind());
        map.put("description", type.getDescription());
        map.put("groupId", type.getGroupId());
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
