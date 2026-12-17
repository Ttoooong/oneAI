package com.oneai.graph;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.contract.graph.GraphDtos.IssueDto;
import com.oneai.contract.graph.GraphDtos.OverviewDto;
import com.oneai.contract.graph.GraphDtos.RelationStat;
import com.oneai.contract.graph.GraphDtos.TypeStat;
import com.oneai.dal.entity.OntologyEdgeEntity;
import com.oneai.dal.entity.OntologyInstanceEntity;
import com.oneai.dal.entity.OntologyIssueEntity;
import com.oneai.dal.entity.OntologySpaceEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyEdgeRepository;
import com.oneai.dal.repo.OntologyGroupRepository;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyIssueRepository;
import com.oneai.dal.repo.OntologyMappingRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import com.oneai.graph.model.TypeDefinition;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 本体治理：健康检查、缺口识别、清理与概览统计。
 *
 * <p>健康检查是本体能不能用的关键——类型建了没实例、关系建了没连线、
 * 属性没描述，都会让检索命中率大幅下降。这里把这些情况显式暴露成问题项。</p>
 */
@Service
public class OntologyGovernanceService {

    private static final String KIND_GAP = "GAP";
    private static final String KIND_HEALTH = "HEALTH";
    private static final int ISOLATION_SCAN_LIMIT = 500;

    private final OntologyTypeRepository typeRepository;
    private final OntologyInstanceRepository instanceRepository;
    private final OntologyEdgeRepository edgeRepository;
    private final OntologyIssueRepository issueRepository;
    private final OntologyGroupRepository groupRepository;
    private final OntologyMappingRepository mappingRepository;
    private final OntologyTypeService typeService;
    private final ObjectMapper objectMapper;

    public OntologyGovernanceService(OntologyTypeRepository typeRepository,
                                     OntologyInstanceRepository instanceRepository,
                                     OntologyEdgeRepository edgeRepository,
                                     OntologyIssueRepository issueRepository,
                                     OntologyGroupRepository groupRepository,
                                     OntologyMappingRepository mappingRepository,
                                     OntologyTypeService typeService,
                                     ObjectMapper objectMapper) {
        this.typeRepository = typeRepository;
        this.instanceRepository = instanceRepository;
        this.edgeRepository = edgeRepository;
        this.issueRepository = issueRepository;
        this.groupRepository = groupRepository;
        this.mappingRepository = mappingRepository;
        this.typeService = typeService;
        this.objectMapper = objectMapper;
    }

    // ---------- 概览 ----------

    public OverviewDto overview(String tenantId, OntologySpaceEntity space) {
        String spaceId = space.getId();
        List<OntologyTypeEntity> types = typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId);

        long objectTypes = types.stream().filter(t -> OntologyTypeService.KIND_OBJECT.equals(t.getKind())).count();
        long relationTypes = types.stream().filter(t -> OntologyTypeService.KIND_RELATION.equals(t.getKind())).count();
        long actionTypes = types.stream().filter(t -> OntologyTypeService.KIND_ACTION.equals(t.getKind())).count();
        long functions = types.stream().filter(t -> OntologyTypeService.KIND_FUNCTION.equals(t.getKind())).count();
        long ruleTypes = types.stream().filter(t -> OntologyTypeService.KIND_RULE.equals(t.getKind())).count();
        long responsibilities = types.stream()
                .filter(t -> OntologyTypeService.KIND_RESPONSIBILITY.equals(t.getKind())).count();
        long processes = types.stream().filter(t -> OntologyTypeService.KIND_PROCESS.equals(t.getKind())).count();
        long groups = groupRepository.countByTenantIdAndSpaceId(tenantId, spaceId);
        long instances = instanceRepository.countByTenantIdAndSpaceId(tenantId, spaceId);
        long edges = edgeRepository.countByTenantIdAndSpaceId(tenantId, spaceId);
        long mappings = mappingRepository.countByTenantIdAndSpaceId(tenantId, spaceId);
        long openIssues = issueRepository.countByTenantIdAndSpaceIdAndKindAndStatus(
                tenantId, spaceId, KIND_HEALTH, "OPEN");
        long openGaps = issueRepository.countByTenantIdAndSpaceIdAndKindAndStatus(
                tenantId, spaceId, KIND_GAP, "OPEN");

        List<TypeStat> topTypes = types.stream()
                .filter(t -> OntologyTypeService.KIND_OBJECT.equals(t.getKind()))
                .sorted((a, b) -> Integer.compare(b.getInstanceCount(), a.getInstanceCount()))
                .limit(5)
                .map(t -> new TypeStat(t.getApiName(), t.getDisplayName(), t.getInstanceCount()))
                .toList();

        List<RelationStat> topRelations = types.stream()
                .filter(t -> OntologyTypeService.KIND_RELATION.equals(t.getKind()))
                .map(t -> new RelationStat(t.getApiName(), t.getDisplayName(),
                        edgeRepository.countByTenantIdAndSpaceIdAndRelationTypeId(tenantId, spaceId, t.getId())))
                .sorted((a, b) -> Long.compare(b.edgeCount(), a.edgeCount()))
                .limit(5)
                .toList();

        return new OverviewDto(
                spaceId,
                space.getName(),
                objectTypes,
                relationTypes,
                actionTypes,
                functions,
                ruleTypes,
                responsibilities,
                processes,
                groups,
                instances,
                edges,
                mappings,
                openIssues,
                openGaps,
                topTypes,
                topRelations);
    }

    // ---------- 健康检查 ----------

    /**
     * 全量扫描并重建问题清单。旧的问题项先清掉，避免脏留。
     */
    @Transactional
    public List<IssueDto> analyze(String tenantId, String spaceId) {
        issueRepository.deleteByTenantIdAndSpaceIdAndKind(tenantId, spaceId, KIND_GAP);
        issueRepository.deleteByTenantIdAndSpaceIdAndKind(tenantId, spaceId, KIND_HEALTH);

        List<OntologyTypeEntity> types = typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId);
        List<OntologyInstanceEntity> instances =
                instanceRepository.findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId);
        List<OntologyEdgeEntity> edges = edgeRepository.findByTenantIdAndSpaceId(tenantId, spaceId);

        List<OntologyIssueEntity> issues = new ArrayList<>();

        for (OntologyTypeEntity type : types) {
            if (OntologyTypeService.KIND_OBJECT.equals(type.getKind()) && type.getInstanceCount() == 0) {
                issues.add(issue(tenantId, spaceId, KIND_GAP, "WARN", "EMPTY_TYPE",
                        "对象类型「" + type.getDisplayName() + "」没有任何实例，检索不会命中",
                        "TYPE", type.getId()));
            }
            if (OntologyTypeService.KIND_RELATION.equals(type.getKind())
                    && edgeRepository.countByTenantIdAndSpaceIdAndRelationTypeId(tenantId, spaceId, type.getId()) == 0) {
                issues.add(issue(tenantId, spaceId, KIND_GAP, "WARN", "EMPTY_RELATION",
                        "关系类型「" + type.getDisplayName() + "」没有任何连线，多跳查询走不通",
                        "TYPE", type.getId()));
            }
            TypeDefinition definition = readDefinition(type.getDefinitionJson());
            for (var property : definition.propertiesOrEmpty()) {
                if (property.description() == null || property.description().isBlank()) {
                    issues.add(issue(tenantId, spaceId, KIND_HEALTH, "INFO", "PROPERTY_NO_DESC",
                            "类型「" + type.getDisplayName() + "」的属性「" + property.displayName() + "」缺少描述",
                            "TYPE", type.getId()));
                }
            }
            if (OntologyTypeService.KIND_RELATION.equals(type.getKind()) && definition.relationSpec() == null) {
                issues.add(issue(tenantId, spaceId, KIND_HEALTH, "WARN", "RELATION_NO_SPEC",
                        "关系类型「" + type.getDisplayName() + "」没有定义两端类型，无法约束数据质量",
                        "TYPE", type.getId()));
            }
            // 三个治理维度：规则缺条件、职责缺角色、流程缺负责人都会让推理无从下手
            if (OntologyTypeService.KIND_RULE.equals(type.getKind())
                    && (definition.ruleSpec() == null || isBlank(definition.ruleSpec().condition()))) {
                issues.add(issue(tenantId, spaceId, KIND_HEALTH, "WARN", "RULE_NO_CONDITION",
                        "业务规则「" + type.getDisplayName() + "」没有条件表达式，规则引擎无法求值",
                        "TYPE", type.getId()));
            }
            if (OntologyTypeService.KIND_RESPONSIBILITY.equals(type.getKind())
                    && (definition.responsibilitySpec() == null
                    || isBlank(definition.responsibilitySpec().role()))) {
                issues.add(issue(tenantId, spaceId, KIND_HEALTH, "WARN", "RESPONSIBILITY_NO_ROLE",
                        "组织职责「" + type.getDisplayName() + "」没有填写角色",
                        "TYPE", type.getId()));
            }
            if (OntologyTypeService.KIND_PROCESS.equals(type.getKind())
                    && (definition.processSpec() == null || isBlank(definition.processSpec().owner()))) {
                issues.add(issue(tenantId, spaceId, KIND_HEALTH, "WARN", "PROCESS_NO_OWNER",
                        "流程阶段「" + type.getDisplayName() + "」没有责任人",
                        "TYPE", type.getId()));
            }
        }

        // 孤立实例：既没有出边也没有入边。数据量大时跳过，避免拖慢检查
        if (instances.size() <= ISOLATION_SCAN_LIMIT) {
            Set<String> linked = new HashSet<>();
            for (OntologyEdgeEntity edge : edges) {
                linked.add(edge.getFromId());
                linked.add(edge.getToId());
            }
            for (OntologyInstanceEntity instance : instances) {
                if (!linked.contains(instance.getId())) {
                    issues.add(issue(tenantId, spaceId, KIND_HEALTH, "INFO", "ISOLATED_INSTANCE",
                            "实例「" + instance.getTitle() + "」没有任何关系，图检索无法从它扩展",
                            "INSTANCE", instance.getId()));
                }
            }
        }

        // 悬空边：端点实例已被删除但边还留着
        Set<String> instanceIds = new LinkedHashSet<>();
        for (OntologyInstanceEntity instance : instances) {
            instanceIds.add(instance.getId());
        }
        for (OntologyEdgeEntity edge : edges) {
            if (!instanceIds.contains(edge.getFromId()) || !instanceIds.contains(edge.getToId())) {
                issues.add(issue(tenantId, spaceId, KIND_HEALTH, "ERROR", "DANGLING_EDGE",
                        "存在指向已删除实例的关系，建议清理", "EDGE", edge.getId()));
            }
        }

        issueRepository.saveAll(issues);
        return issues.stream().map(this::toDto).toList();
    }

    public List<IssueDto> listIssues(String tenantId, String spaceId, String kind) {
        String normalized = kind == null || kind.isBlank() ? KIND_HEALTH : kind.toUpperCase();
        return issueRepository.findByTenantIdAndSpaceIdAndKindOrderBySeverityAscCreatedAtDesc(
                        tenantId, spaceId, normalized)
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public IssueDto updateIssueStatus(String tenantId, String issueId, String status) {
        OntologyIssueEntity entity = issueRepository.findByIdAndTenantId(issueId, tenantId)
                .orElseThrow(() -> com.oneai.common.error.ApiException.notFound("问题项不存在"));
        entity.setStatus(status == null ? "OPEN" : status.toUpperCase());
        entity.setUpdatedAt(Instant.now());
        return toDto(issueRepository.save(entity));
    }

    // ---------- 清理 ----------

    /**
     * 清理：删除孤立实例与悬空边，并把已解决的问题项归档。
     *
     * @return 清理摘要
     */
    @Transactional
    public CleanupResult cleanup(String tenantId, String spaceId) {
        List<OntologyInstanceEntity> instances =
                instanceRepository.findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId);
        List<OntologyEdgeEntity> edges = edgeRepository.findByTenantIdAndSpaceId(tenantId, spaceId);

        Set<String> instanceIds = new LinkedHashSet<>();
        for (OntologyInstanceEntity instance : instances) {
            instanceIds.add(instance.getId());
        }

        List<OntologyEdgeEntity> dangling = edges.stream()
                .filter(e -> !instanceIds.contains(e.getFromId()) || !instanceIds.contains(e.getToId()))
                .toList();
        if (!dangling.isEmpty()) {
            edgeRepository.deleteAll(dangling);
        }

        Set<String> linked = new HashSet<>();
        for (OntologyEdgeEntity edge : edges) {
            if (!dangling.contains(edge)) {
                linked.add(edge.getFromId());
                linked.add(edge.getToId());
            }
        }
        List<OntologyInstanceEntity> isolated = instances.stream()
                .filter(i -> !linked.contains(i.getId()))
                .toList();

        for (OntologyInstanceEntity instance : isolated) {
            instanceRepository.delete(instance);
        }

        List<OntologyIssueEntity> resolved = new ArrayList<>();
        for (OntologyIssueEntity issue : issueRepository
                .findByTenantIdAndSpaceIdAndStatusOrderByCreatedAtDesc(tenantId, spaceId, "OPEN")) {
            issue.setStatus("RESOLVED");
            issue.setUpdatedAt(Instant.now());
            resolved.add(issue);
        }
        issueRepository.saveAll(resolved);

        return new CleanupResult(isolated.size(), dangling.size(), resolved.size());
    }

    public record CleanupResult(int removedInstances, int removedEdges, int resolvedIssues) {
    }

    private OntologyIssueEntity issue(String tenantId, String spaceId, String kind, String severity,
                                      String code, String message, String targetKind, String targetId) {
        OntologyIssueEntity entity = new OntologyIssueEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setSpaceId(spaceId);
        entity.setKind(kind);
        entity.setSeverity(severity);
        entity.setCode(code);
        entity.setMessage(message.length() > 512 ? message.substring(0, 512) : message);
        entity.setTargetKind(targetKind);
        entity.setTargetId(targetId);
        entity.setStatus("OPEN");
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(entity.getCreatedAt());
        return entity;
    }

    private IssueDto toDto(OntologyIssueEntity entity) {
        return new IssueDto(
                entity.getId(),
                entity.getKind(),
                entity.getSeverity(),
                entity.getCode(),
                entity.getMessage(),
                entity.getTargetKind(),
                entity.getTargetId(),
                entity.getStatus(),
                entity.getCreatedAt());
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private TypeDefinition readDefinition(String json) {        if (json == null || json.isBlank()) {
            return TypeDefinition.empty();
        }
        try {
            return objectMapper.readValue(json, TypeDefinition.class);
        } catch (Exception e) {
            return TypeDefinition.empty();
        }
    }
}
