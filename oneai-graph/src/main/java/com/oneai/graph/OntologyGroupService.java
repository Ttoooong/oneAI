package com.oneai.graph;

import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.CreateGroupRequest;
import com.oneai.contract.graph.GraphDtos.GroupDto;
import com.oneai.dal.entity.OntologyGroupEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyGroupRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 类型组：对象类型与关系类型的目录归类。
 */
@Service
public class OntologyGroupService {

    private final OntologyGroupRepository groupRepository;
    private final OntologyTypeRepository typeRepository;
    private final OntologyHistoryService historyService;

    public OntologyGroupService(OntologyGroupRepository groupRepository,
                                OntologyTypeRepository typeRepository,
                                OntologyHistoryService historyService) {
        this.groupRepository = groupRepository;
        this.typeRepository = typeRepository;
        this.historyService = historyService;
    }

    public List<GroupDto> list(String tenantId, String spaceId) {
        return groupRepository.findByTenantIdAndSpaceIdOrderBySortOrderAsc(tenantId, spaceId)
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public GroupDto create(String tenantId, String spaceId, CreateGroupRequest request, String operatorId) {
        OntologyGroupEntity entity = new OntologyGroupEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setSpaceId(spaceId);
        entity.setGroupKey(request.groupKey().trim());
        entity.setName(request.name().trim());
        entity.setDescription(request.description());
        entity.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        entity.setCreatedAt(Instant.now());
        GroupDto dto = toDto(groupRepository.save(entity));
        historyService.record(tenantId, spaceId, "GROUP", entity.getId(), entity.getName(), "CREATE",
                null, dto, operatorId);
        return dto;
    }

    @Transactional
    public GroupDto update(String tenantId, String spaceId, String groupId, CreateGroupRequest request,
                           String operatorId) {
        OntologyGroupEntity entity = require(tenantId, groupId);
        GroupDto before = toDto(entity);
        if (request.name() != null && !request.name().isBlank()) {
            entity.setName(request.name().trim());
        }
        if (request.description() != null) {
            entity.setDescription(request.description());
        }
        if (request.sortOrder() != null) {
            entity.setSortOrder(request.sortOrder());
        }
        GroupDto after = toDto(groupRepository.save(entity));
        historyService.record(tenantId, spaceId, "GROUP", entity.getId(), entity.getName(), "UPDATE",
                before, after, operatorId);
        return after;
    }

    /**
     * 删除组：组内类型不删除，只解绑，避免误删建模成果。
     */
    @Transactional
    public void delete(String tenantId, String spaceId, String groupId, String operatorId) {
        OntologyGroupEntity entity = require(tenantId, groupId);
        List<OntologyTypeEntity> bound = typeRepository
                .findByTenantIdAndSpaceIdAndKindInOrderByKindAscDisplayNameAsc(tenantId, spaceId,
                        List.of("OBJECT", "RELATION", "ACTION", "FUNCTION", "RULE", "RESPONSIBILITY", "PROCESS"))
                .stream()
                .filter(t -> groupId.equals(t.getGroupId()))
                .toList();
        for (OntologyTypeEntity type : bound) {
            type.setGroupId(null);
            type.setUpdatedAt(Instant.now());
            typeRepository.save(type);
        }
        groupRepository.delete(entity);
        historyService.record(tenantId, spaceId, "GROUP", groupId, entity.getName(), "DELETE",
                toDto(entity), null, operatorId);
    }

    public OntologyGroupEntity require(String tenantId, String groupId) {
        return groupRepository.findByIdAndTenantId(groupId, tenantId)
                .orElseThrow(() -> ApiException.notFound("类型组不存在"));
    }

    private GroupDto toDto(OntologyGroupEntity entity) {
        long typeCount = typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(entity.getTenantId(), entity.getSpaceId())
                .stream()
                .filter(t -> entity.getId().equals(t.getGroupId()))
                .count();
        return new GroupDto(
                entity.getId(),
                entity.getGroupKey(),
                entity.getName(),
                entity.getDescription(),
                entity.getSortOrder(),
                typeCount,
                entity.getCreatedAt());
    }
}
