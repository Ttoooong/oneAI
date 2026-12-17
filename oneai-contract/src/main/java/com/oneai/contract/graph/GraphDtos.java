package com.oneai.contract.graph;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 知识图谱本体契约：空间、类型、组、实例、关系、映射、定义包、历史、问题、图查询。
 *
 * <p>类型用 {@code kind} 区分四类：OBJECT 对象类型、RELATION 关系类型、
 * ACTION 动作类型、FUNCTION 函数。差异部分由各自的 spec 字段承载。</p>
 */
public final class GraphDtos {

    private GraphDtos() {
    }

    // ---------- 空间 ----------

    public record SpaceDto(
            String id,
            String spaceKey,
            String name,
            String description,
            String icon,
            String status,
            long objectTypeCount,
            long relationTypeCount,
            long instanceCount,
            long edgeCount,
            Instant createdAt) {
    }

    public record CreateSpaceRequest(
            @NotBlank @Size(max = 64) String spaceKey,
            @NotBlank @Size(max = 128) String name,
            @Size(max = 512) String description,
            @Size(max = 8) String icon) {
    }

    public record UpdateSpaceRequest(
            @Size(max = 128) String name,
            @Size(max = 512) String description,
            @Size(max = 8) String icon,
            String status) {
    }

    // ---------- 属性定义 ----------

    /** 属性类型：TEXT / NUMBER / BOOLEAN / DATE / DATETIME / ENUM / REFERENCE / JSON。 */
    public record PropertyDef(
            @NotBlank @Size(max = 128) String apiName,
            @NotBlank @Size(max = 128) String displayName,
            String propertyType,
            Boolean required,
            @Size(max = 512) String description,
            List<String> enumValues,
            /** REFERENCE 类型时指向的对象类型 apiName。 */
            String referenceType) {
    }

    /** 关系规格：两端类型与基数。 */
    public record RelationSpec(
            String sourceTypeApiName,
            String targetTypeApiName,
            /** ONE_TO_ONE / ONE_TO_MANY / MANY_TO_ONE / MANY_TO_MANY。 */
            String cardinality,
            Boolean directed) {
    }

    /** 动作规格：参数、校验、执行效果与审批要求。 */
    public record ActionSpec(
            List<PropertyDef> parameters,
            String validationExpression,
            String effectDescription,
            Boolean requiresApproval,
            /** 执行后要写回实例的属性变更：property 为属性 apiName，expression 为受限表达式。 */
            List<PropertyEffect> effects) {
    }

    /** 动作执行时对单个属性的赋值表达式。 */
    public record PropertyEffect(
            @NotBlank @Size(max = 128) String property,
            @NotBlank @Size(max = 512) String expression) {
    }

    /** 函数规格：入参、返回类型与表达式。 */
    public record FunctionSpec(
            List<PropertyDef> parameters,
            String returnType,
            String body) {
    }

    /**
     * 业务规则规格：条件成立时给出结论或约束。
     *
     * <p>条件是受限表达式（形如 {@code price > 0 AND stock >= 0}），由规则引擎求值，
     * 不执行任意脚本，避免本体定义变成代码执行入口。</p>
     */
    public record RuleSpec(
            /** 作用的业务对象类型 apiName，空表示对所有对象类型生效。 */
            String appliesToTypeApiName,
            /** 条件表达式，字段名取实例属性 apiName，支持 AND / OR 与比较运算符。 */
            String condition,
            /** 条件成立后的结论，也是命中的提示文案。 */
            String consequence,
            /** ERROR / WARN / INFO。 */
            String severity,
            Boolean enabled,
            /** true 表示用作前置校验：条件不成立时阻止写入；false 表示用于推理：成立时产出结论。 */
            Boolean asConstraint) {
    }

    /** 组织职责规格：组织单元、角色与职责的归属关系。 */
    public record ResponsibilitySpec(
            String orgUnit,
            String role,
            String duty,
            /** 上级职责/组织单元的 apiName，用于构造汇报或分解链条。 */
            String parentApiName) {
    }

    /** 流程逻辑规格：阶段、顺序、责任人与上下游。 */
    public record ProcessSpec(
            String stage,
            Integer order,
            String owner,
            String inputs,
            String outputs,
            String nextApiName) {
    }

    // ---------- 类型 ----------

    public record TypeDto(
            String id,
            String kind,
            String apiName,
            String displayName,
            String description,
            String groupId,
            String groupName,
            String status,
            int instanceCount,
            List<PropertyDef> properties,
            RelationSpec relationSpec,
            ActionSpec actionSpec,
            FunctionSpec functionSpec,
            RuleSpec ruleSpec,
            ResponsibilitySpec responsibilitySpec,
            ProcessSpec processSpec,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record CreateTypeRequest(
            @NotBlank String kind,
            @NotBlank @Size(max = 128) String apiName,
            @NotBlank @Size(max = 128) String displayName,
            @Size(max = 1024) String description,
            String groupId,
            List<PropertyDef> properties,
            RelationSpec relationSpec,
            ActionSpec actionSpec,
            FunctionSpec functionSpec,
            RuleSpec ruleSpec,
            ResponsibilitySpec responsibilitySpec,
            ProcessSpec processSpec) {
    }

    public record UpdateTypeRequest(
            @Size(max = 128) String displayName,
            @Size(max = 1024) String description,
            String groupId,
            String status,
            List<PropertyDef> properties,
            RelationSpec relationSpec,
            ActionSpec actionSpec,
            FunctionSpec functionSpec,
            RuleSpec ruleSpec,
            ResponsibilitySpec responsibilitySpec,
            ProcessSpec processSpec) {
    }

    // ---------- 类型组 ----------

    public record GroupDto(
            String id,
            String groupKey,
            String name,
            String description,
            int sortOrder,
            long typeCount,
            Instant createdAt) {
    }

    public record CreateGroupRequest(
            @NotBlank @Size(max = 128) String groupKey,
            @NotBlank @Size(max = 128) String name,
            @Size(max = 512) String description,
            Integer sortOrder) {
    }

    // ---------- 实例 ----------

    public record InstanceDto(
            String id,
            String typeId,
            String typeApiName,
            String typeDisplayName,
            String businessKey,
            String title,
            Map<String, Object> properties,
            String source,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record CreateInstanceRequest(
            @NotBlank String typeId,
            @NotBlank @Size(max = 256) String businessKey,
            @NotBlank @Size(max = 512) String title,
            Map<String, Object> properties) {
    }

    public record UpdateInstanceRequest(
            @Size(max = 512) String title,
            Map<String, Object> properties) {
    }

    // ---------- 关系 ----------

    public record EdgeDto(
            String id,
            String relationTypeId,
            String relationApiName,
            String relationDisplayName,
            String fromId,
            String fromTitle,
            String toId,
            String toTitle,
            Map<String, Object> properties,
            Instant createdAt) {
    }

    public record CreateEdgeRequest(
            @NotBlank String relationTypeId,
            @NotBlank String fromId,
            @NotBlank String toId,
            Map<String, Object> properties) {
    }

    // ---------- 图查询 ----------

    public record GraphNode(
            String id,
            String typeId,
            String typeApiName,
            String typeDisplayName,
            String title,
            String businessKey,
            int hop,
            Map<String, Object> properties) {
    }

    public record GraphEdge(
            String id,
            String relationTypeId,
            String relationDisplayName,
            String fromId,
            String toId,
            /** 方向是否与关系定义一致，反查时为 false，前端据此画箭头。 */
            boolean forward) {
    }

    public record GraphSlice(
            List<GraphNode> nodes,
            List<GraphEdge> edges,
            List<String> seedIds,
            boolean truncated) {
    }

    public record ExpandRequest(
            List<String> seedIds,
            Integer maxHops,
            Integer nodeLimit) {
    }

    // ---------- 搜索 ----------

    public record SearchHit(
            String kind,
            String id,
            String title,
            String subtitle,
            String typeApiName,
            String groupName,
            double score) {
    }

    public record SearchResponse(
            String query,
            int total,
            List<SearchHit> hits,
            Map<String, Integer> kindCounts) {
    }

    // ---------- 映射 ----------

    public record MappingDto(
            String id,
            String name,
            String sourceKind,
            String sourceRef,
            String targetTypeId,
            String targetTypeName,
            String status,
            Instant lastRunAt,
            String lastRunSummary,
            Map<String, Object> rules,
            Instant createdAt) {
    }

    public record CreateMappingRequest(
            @NotBlank @Size(max = 128) String name,
            @NotBlank String sourceKind,
            String sourceRef,
            String targetTypeId,
            Map<String, Object> rules) {
    }

    public record RunMappingRequest(
            /** 直接投喂文本时使用；为空则从 sourceRef 指向的知识库读取分块。 */
            String text,
            Integer maxChunks) {
    }

    public record RunMappingResponse(
            String status,
            int createdObjects,
            int createdRelations,
            int skipped,
            String summary) {
    }

    // ---------- 定义包 ----------

    public record PackageDto(
            String id,
            String name,
            String version,
            String status,
            int typeCount,
            int groupCount,
            Instant createdAt,
            Instant publishedAt) {
    }

    public record CreatePackageRequest(
            @NotBlank @Size(max = 128) String name,
            @Size(max = 32) String version) {
    }

    // ---------- 历史 ----------

    public record HistoryDto(
            String id,
            String targetKind,
            String targetId,
            String targetName,
            String action,
            Map<String, Object> before,
            Map<String, Object> after,
            String operatorId,
            Instant createdAt) {
    }

    // ---------- 问题 ----------

    public record IssueDto(
            String id,
            String kind,
            String severity,
            String code,
            String message,
            String targetKind,
            String targetId,
            String status,
            Instant createdAt) {
    }

    // ---------- 概览 ----------

    public record OverviewDto(
            String spaceId,
            String spaceName,
            long objectTypes,
            long relationTypes,
            long actionTypes,
            long functions,
            /** 业务规则数量。 */
            long ruleTypes,
            /** 组织职责条目数量。 */
            long responsibilities,
            /** 流程阶段数量。 */
            long processes,
            long groups,
            long instances,
            long edges,
            long mappings,
            long openIssues,
            long openGaps,
            List<TypeStat> topTypes,
            List<RelationStat> topRelations) {
    }

    public record TypeStat(String apiName, String displayName, long instanceCount) {
    }

    public record RelationStat(String apiName, String displayName, long edgeCount) {
    }

    // ---------- 通用分页 ----------

    /** 分页结果。列表接口统一返回该结构，避免一次拉全量。 */
    public record PageResult<T>(
            List<T> items,
            long total,
            int page,
            int size,
            boolean hasMore) {

        public static <T> PageResult<T> of(List<T> items, long total, int page, int size) {
            int safeSize = Math.max(1, size);
            boolean hasMore = (long) (page + 1) * safeSize < total;
            return new PageResult<>(items, total, page, safeSize, hasMore);
        }
    }

    public record GraphSliceRequest(
            String typeId,
            String keyword,
            Integer limit) {
    }

    // ---------- 实体级语义检索 ----------

    public record EntityVectorHit(
            String instanceId,
            String typeId,
            String typeApiName,
            String typeDisplayName,
            String title,
            String businessKey,
            double score) {
    }

    public record EntityVectorResponse(
            String query,
            int total,
            List<EntityVectorHit> hits,
            /** 索引规模，便于前端提示"已向量化 N 个实例"。 */
            int indexed) {
    }

    // ---------- Text2Cypher ----------

    /** 自然语言问图：question 为空时直接执行 cypher。 */
    public record CypherRequest(
            String question,
            String cypher,
            Integer limit) {
    }

    public record CypherResponse(
            String engine,
            String cypher,
            List<Map<String, Object>> rows,
            int count,
            long elapsedMs,
            List<String> warnings) {
    }

    // ---------- 推理路径追溯 ----------

    public record TraceDto(
            String id,
            String spaceId,
            String query,
            List<String> seedTitles,
            int nodeCount,
            int edgeCount,
            int factCount,
            String origin,
            long elapsedMs,
            /** 关联的助手消息 ID，便于从某条回答回看依据；工作流或手工触发时为空。 */
            String messageId,
            /** 用户反馈：true 有用 / false 无用 / null 未评价。 */
            Boolean useful,
            String feedback,
            Instant createdAt) {
    }

    public record TraceDetailDto(
            TraceDto summary,
            GraphSlice slice,
            List<String> facts,
            String text) {
    }

    // ---------- 规则推理 ----------

    public record RuleEvaluateRequest(
            @NotBlank String instanceId) {
    }

    public record RuleViolation(
            String ruleId,
            String ruleName,
            String severity,
            String message,
            String consequence) {
    }

    public record RuleInference(
            String ruleId,
            String ruleName,
            String conclusion,
            String path) {
    }

    public record RuleEvaluationResponse(
            String instanceId,
            String instanceTitle,
            boolean passed,
            List<RuleViolation> violations,
            List<RuleInference> inferences,
            List<String> path) {
    }

    // ---------- 导入导出 ----------

    public record ExportBundle(
            String format,
            String spaceKey,
            String spaceName,
            Instant exportedAt,
            int groupCount,
            int typeCount,
            int instanceCount,
            int edgeCount,
            Map<String, Object> payload) {
    }

    public record ImportRequest(
            /** 由导出接口产出的 payload 部分，兼容直接传整个导出结果。 */
            Map<String, Object> bundle,
            /** true 表示同名类型覆盖更新，否则跳过。 */
            Boolean overwrite) {
    }

    public record ImportResult(
            int groups,
            int types,
            int instances,
            int edges,
            int skipped,
            List<String> warnings) {
    }

    // ---------- 动作与函数运行时 ----------

    public record ActionExecuteRequest(
            @NotBlank String instanceId,
            /** 动作参数，键为 ActionSpec.parameters 里的 apiName。 */
            Map<String, Object> parameters,
            /** 需要审批的动作必须显式带上 true 才能执行。 */
            Boolean approved) {
    }

    public record ActionExecuteResponse(
            String actionId,
            String actionName,
            List<String> appliedChanges,
            InstanceDto instance,
            List<String> path) {
    }

    public record FunctionInvokeRequest(
            Map<String, Object> parameters) {
    }

    public record FunctionInvokeResponse(
            String functionId,
            String functionName,
            String returnType,
            Object value) {
    }

    // ---------- 定义包差异与回滚 ----------

    public record TypeDiff(
            String apiName,
            String displayName,
            String kind,
            List<String> changes) {
    }

    public record PackageDiffDto(
            String packageId,
            String packageName,
            String packageVersion,
            List<TypeDiff> added,
            List<TypeDiff> removed,
            List<TypeDiff> changed,
            boolean identical) {
    }

    public record RestoreResult(
            String targetKind,
            String targetId,
            String action,
            String message) {
    }

    // ---------- 图引擎健康 ----------

    public record GraphHealthDto(
            String engine,
            long instanceCount,
            long edgeCount,
            long graphNodeCount,
            long graphEdgeCount,
            boolean consistent,
            List<String> warnings) {
    }

    public record GraphRebuildResult(
            String engine,
            int instances,
            int edges,
            long elapsedMs) {
    }

    // ---------- 推理反馈 ----------

    public record TraceFeedbackRequest(
            @jakarta.validation.constraints.NotNull Boolean useful,
            @Size(max = 512) String comment) {
    }

    public record TraceStatsDto(
            long total,
            long rated,
            long useful,
            double usefulRate,
            double avgFacts,
            List<String> topSeeds) {
    }
}
