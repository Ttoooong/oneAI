package com.oneai.graph;

import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.CreateSpaceRequest;
import com.oneai.contract.graph.GraphDtos.SpaceDto;
import com.oneai.contract.graph.GraphDtos.UpdateSpaceRequest;
import com.oneai.dal.entity.OntologySpaceEntity;
import com.oneai.dal.repo.OntologyEdgeRepository;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyIssueRepository;
import com.oneai.dal.repo.OntologyMappingRepository;
import com.oneai.dal.repo.OntologyPackageRepository;
import com.oneai.dal.repo.OntologySpaceRepository;
import com.oneai.dal.repo.OntologyTraceRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import com.oneai.graph.query.GraphIndexer;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 本体空间：一个业务域的本体容器。租户首次进入时自动建一个默认空间。
 */
@Service
public class OntologySpaceService {

    private static final String KIND_OBJECT = "OBJECT";
    private static final String KIND_RELATION = "RELATION";

    private final OntologySpaceRepository spaceRepository;
    private final OntologyTypeRepository typeRepository;
    private final OntologyInstanceRepository instanceRepository;
    private final OntologyEdgeRepository edgeRepository;
    private final OntologyMappingRepository mappingRepository;
    private final OntologyPackageRepository packageRepository;
    private final OntologyIssueRepository issueRepository;
    private final OntologyTraceRepository traceRepository;
    private final OntologyHistoryService historyService;
    private final OntologyVectorService vectorService;
    private final GraphIndexer graphIndexer;

    public OntologySpaceService(OntologySpaceRepository spaceRepository,
                                OntologyTypeRepository typeRepository,
                                OntologyInstanceRepository instanceRepository,
                                OntologyEdgeRepository edgeRepository,
                                OntologyMappingRepository mappingRepository,
                                OntologyPackageRepository packageRepository,
                                OntologyIssueRepository issueRepository,
                                OntologyTraceRepository traceRepository,
                                OntologyHistoryService historyService,
                                OntologyVectorService vectorService,
                                GraphIndexer graphIndexer) {
        this.spaceRepository = spaceRepository;
        this.typeRepository = typeRepository;
        this.instanceRepository = instanceRepository;
        this.edgeRepository = edgeRepository;
        this.mappingRepository = mappingRepository;
        this.packageRepository = packageRepository;
        this.issueRepository = issueRepository;
        this.traceRepository = traceRepository;
        this.historyService = historyService;
        this.vectorService = vectorService;
        this.graphIndexer = graphIndexer;
    }

    /**
     * 列出空间；租户一个都没有时自动创建默认空间，保证前端首次进入有落脚点。
     */
    @Transactional
    public List<SpaceDto> list(String tenantId) {
        List<OntologySpaceEntity> spaces = spaceRepository.findByTenantIdOrderByCreatedAtAsc(tenantId);
        if (spaces.isEmpty()) {
            spaces = List.of(createDefault(tenantId));
        }
        return spaces.stream().map(this::toDto).toList();
    }

    @Transactional
    public SpaceDto create(String tenantId, CreateSpaceRequest request) {
        String spaceKey = request.spaceKey().trim();
        spaceRepository.findByTenantIdAndSpaceKey(tenantId, spaceKey).ifPresent(existing -> {
            throw ApiException.conflict("空间标识已存在：" + spaceKey);
        });
        OntologySpaceEntity entity = new OntologySpaceEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setSpaceKey(spaceKey);
        entity.setName(request.name().trim());
        entity.setDescription(request.description());
        entity.setIcon(request.icon() == null || request.icon().isBlank() ? "本" : request.icon().trim());
        entity.setStatus("ACTIVE");
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(entity.getCreatedAt());
        return toDto(spaceRepository.save(entity));
    }

    public SpaceDto get(String tenantId, String spaceId) {
        return toDto(require(tenantId, spaceId));
    }

    @Transactional
    public SpaceDto update(String tenantId, String spaceId, UpdateSpaceRequest request) {
        OntologySpaceEntity entity = require(tenantId, spaceId);
        if (request.name() != null && !request.name().isBlank()) {
            entity.setName(request.name().trim());
        }
        if (request.description() != null) {
            entity.setDescription(request.description());
        }
        if (request.icon() != null && !request.icon().isBlank()) {
            entity.setIcon(request.icon().trim());
        }
        if (request.status() != null && !request.status().isBlank()) {
            entity.setStatus(request.status().toUpperCase());
        }
        entity.setUpdatedAt(Instant.now());
        return toDto(spaceRepository.save(entity));
    }

    /**
     * 删除空间：连带清掉类型、实例与关系。历史保留，便于追溯。
     */
    @Transactional
    public void delete(String tenantId, String spaceId, String operatorId) {
        OntologySpaceEntity entity = require(tenantId, spaceId);
        long instances = instanceRepository.countByTenantIdAndSpaceId(tenantId, spaceId);
        long spaces = spaceRepository.countByTenantId(tenantId);
        if (spaces <= 1) {
            throw ApiException.validation("至少保留一个本体空间");
        }
        edgeRepository.deleteAll(edgeRepository.findByTenantIdAndSpaceId(tenantId, spaceId));
        instanceRepository.deleteAll(instanceRepository.findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId));
        typeRepository.deleteAll(typeRepository.findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId));
        // 空间删除必须把映射、定义包、问题项、推理轨迹一并清掉，否则会留下指向已删空间的孤儿数据
        mappingRepository.deleteByTenantIdAndSpaceId(tenantId, spaceId);
        packageRepository.deleteByTenantIdAndSpaceId(tenantId, spaceId);
        issueRepository.deleteByTenantIdAndSpaceId(tenantId, spaceId);
        traceRepository.deleteByTenantIdAndSpaceId(tenantId, spaceId);
        graphIndexer.deleteSpace(tenantId, spaceId);
        vectorService.invalidate(tenantId, spaceId);
        spaceRepository.delete(entity);
        historyService.record(tenantId, spaceId, "SPACE", entity.getId(), entity.getName(), "DELETE",
                null, null, operatorId);
        if (instances > 0) {
            // 实例随空间一并清理，历史里留痕即可
            historyService.record(tenantId, spaceId, "SPACE", entity.getId(), entity.getName(), "CLEANUP",
                    null, "清理实例 " + instances + " 个", operatorId);
        }
    }

    public OntologySpaceEntity require(String tenantId, String spaceId) {
        return spaceRepository.findByIdAndTenantId(spaceId, tenantId)
                .orElseThrow(() -> ApiException.notFound("本体空间不存在"));
    }

    /**
     * 解析空间：不传 spaceId 时取该租户第一个空间。
     */
    @Transactional
    public OntologySpaceEntity resolveOrDefault(String tenantId, String spaceId) {
        if (spaceId != null && !spaceId.isBlank()) {
            return require(tenantId, spaceId);
        }
        List<OntologySpaceEntity> spaces = spaceRepository.findByTenantIdOrderByCreatedAtAsc(tenantId);
        if (spaces.isEmpty()) {
            return createDefault(tenantId);
        }
        return spaces.get(0);
    }

    private OntologySpaceEntity createDefault(String tenantId) {
        OntologySpaceEntity entity = new OntologySpaceEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setSpaceKey("default");
        entity.setName("默认本体空间");
        entity.setDescription("租户初始本体空间，可重命名或新建更多业务域");
        entity.setIcon("本");
        entity.setStatus("ACTIVE");
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(entity.getCreatedAt());
        return spaceRepository.save(entity);
    }

    private SpaceDto toDto(OntologySpaceEntity entity) {
        String tenantId = entity.getTenantId();
        String spaceId = entity.getId();
        long objectTypes = typeRepository.countByTenantIdAndSpaceIdAndKind(tenantId, spaceId, KIND_OBJECT);
        long relationTypes = typeRepository.countByTenantIdAndSpaceIdAndKind(tenantId, spaceId, KIND_RELATION);
        long instances = instanceRepository.countByTenantIdAndSpaceId(tenantId, spaceId);
        long edges = edgeRepository.countByTenantIdAndSpaceId(tenantId, spaceId);
        return new SpaceDto(
                spaceId,
                entity.getSpaceKey(),
                entity.getName(),
                entity.getDescription(),
                entity.getIcon(),
                entity.getStatus(),
                objectTypes,
                relationTypes,
                instances,
                edges,
                entity.getCreatedAt());
    }
}
