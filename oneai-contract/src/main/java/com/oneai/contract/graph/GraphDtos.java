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

    /** 动作规格：参数、校验与执行效果说明。 */
    public record ActionSpec(
            List<PropertyDef> parameters,
            String validationExpression,
            String effectDescription,
            Boolean requiresApproval) {
    }

    /** 函数规格：入参、返回类型与表达式。 */
    public record FunctionSpec(
            List<PropertyDef> parameters,
            String returnType,
            String body) {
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
            FunctionSpec functionSpec) {
    }

    public record UpdateTypeRequest(
            @Size(max = 128) String displayName,
            @Size(max = 1024) String description,
            String groupId,
            String status,
            List<PropertyDef> properties,
            RelationSpec relationSpec,
            ActionSpec actionSpec,
            FunctionSpec functionSpec) {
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
}
