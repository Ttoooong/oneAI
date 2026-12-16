package com.oneai.contract.studio;

import com.oneai.contract.chat.ChatDtos.Citation;
import com.oneai.contract.usage.UsageDtos.UsageSummary;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 应用编排域的对外契约：应用、工作流、Agent 对话、MCP、技能、工作台概览。
 *
 * <p>应用配置使用 {@code Map} 承载，因为对话应用、工作流应用、Agent 应用的配置结构不同，
 * 由各自的业务逻辑解析，避免契约层出现大量弱区分的字段。
 */
public final class StudioDtos {

    private StudioDtos() {
    }

    /** 应用类型常量。 */
    public static final String TYPE_CHAT = "CHAT";
    public static final String TYPE_WORKFLOW = "WORKFLOW";
    public static final String TYPE_AGENT = "AGENT";

    public record AppView(
            String id,
            String name,
            String type,
            String description,
            String icon,
            boolean published,
            Map<String, Object> config,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record CreateAppRequest(
            @NotBlank @Size(max = 128) String name,
            @NotBlank String type,
            @Size(max = 512) String description,
            String icon,
            Map<String, Object> config) {
    }

    /**
     * 门户条目：一个已发布应用的对外展示信息。
     *
     * <p>门户面向最终用户，只暴露名称、描述、类型与开场白，不暴露内部配置；
     * 三种应用类型（对话应用 / 工作流 / Agent）统一在此列出，用户点进去即可对话。
     */
    public record PortalItem(
            String id,
            String name,
            String type,
            String description,
            String icon,
            String openingMessage,
            Instant updatedAt) {
    }

    /** 门户应用列表：已发布应用 + 当前用户的草稿数量提示。 */
    public record PortalView(List<PortalItem> published, long draftCount) {
    }

    public record UpdateAppRequest(
            @Size(max = 128) String name,
            @Size(max = 512) String description,
            String icon,
            Boolean published,
            Map<String, Object> config) {
    }

    public record WorkflowNode(
            String id,
            String type,
            String name,
            int x,
            int y,
            Map<String, Object> config) {
    }

    public record WorkflowEdge(
            String id,
            String source,
            String target,
            String sourceHandle) {
    }

    public record WorkflowGraph(List<WorkflowNode> nodes, List<WorkflowEdge> edges) {
    }

    public record RunWorkflowRequest(@Size(max = 20000) String input) {
    }

    public record WorkflowStepView(
            String nodeId,
            String nodeName,
            String type,
            String status,
            String input,
            String output,
            int durationMs) {
    }

    public record WorkflowRunView(
            String id,
            String status,
            String input,
            String output,
            List<WorkflowStepView> steps,
            String error,
            int durationMs,
            Instant startedAt) {
    }

    public record AgentChatMessage(String role, String content) {
    }

    public record AgentChatRequest(
            @NotBlank @Size(max = 20000) String message,
            List<AgentChatMessage> history,
            List<String> knowledgeBaseIds,
            Map<String, String> variables,
            List<String> fileIds) {
    }

    /** Agent 单步轨迹：THOUGHT / TOOL_CALL / ANSWER。 */
    public record AgentStepView(int seq, String type, String toolName, String arguments,
                                String result, long latencyMs, boolean ok) {
    }

    /** Agent 运行结果：最终回答 + 轨迹 + 引用 + token 估算。 */
    public record AgentRunView(String runId, String output, List<AgentStepView> steps,
                               List<Citation> citations, int promptTokens, int completionTokens) {
    }

    /** 运行历史摘要。 */
    public record AgentRunSummaryView(String id, String appId, String status, String input, String output,
                                      int stepCount, int promptTokens, int completionTokens,
                                      long durationMs, String error, java.time.Instant createdAt) {
    }

    /** 运行详情：摘要 + 完整轨迹。 */
    public record AgentRunDetailView(AgentRunSummaryView run, List<AgentStepView> steps) {
    }

    /** 应用当前可用的工具（MCP / 技能），供控制台展示与调试。 */
    public record ToolView(String name, String description, String source, String inputSchema) {
    }

    public record McpToolView(String name, String description, Map<String, Object> inputSchema) {
    }

    public record McpServerView(
            String id,
            String name,
            String endpoint,
            String transport,
            boolean enabled,
            String status,
            String lastError,
            List<McpToolView> tools,
            Map<String, String> headers,
            Instant lastCheckedAt,
            int consecutiveFailures,
            Instant createdAt) {
    }

    /** 聚合工具：跨 MCP 服务器的统一工具视图。 */
    public record AggregateToolView(String serverId, String serverName, String name,
                                    String description, Map<String, Object> inputSchema) {
    }

    public record CreateMcpServerRequest(
            @NotBlank @Size(max = 128) String name,
            @NotBlank @Size(max = 512) String endpoint,
            String transport,
            Map<String, String> headers,
            Boolean enabled) {
    }

    public record CallMcpToolRequest(@NotBlank String toolName, Map<String, Object> arguments) {
    }

    public record CallMcpToolResponse(String content, Object raw) {
    }

    public record SkillParam(String name, String type, String description, boolean required) {
    }

    public record SkillView(
            String id,
            String name,
            String description,
            String category,
            String prompt,
            List<SkillParam> params,
            boolean enabled,
            boolean builtin,
            int usageCount,
            int publishedVersion,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record PublishSkillRequest(@Size(max = 512) String changelog) {
    }

    public record SkillVersionView(String id, String skillId, int version, String prompt,
                                   List<SkillParam> params, String changelog, String publishedBy,
                                   Instant publishedAt) {
    }

    public record QuotaPolicyView(String id, String scope, String target, int limitPerMinute,
                                  boolean enabled, Instant createdAt) {
    }

    public record CreateQuotaPolicyRequest(
            @NotBlank @Size(max = 16) String scope,
            @NotBlank @Size(max = 128) String target,
            Integer limitPerMinute,
            Boolean enabled) {
    }

    public record CreateSkillRequest(
            @NotBlank @Size(max = 128) String name,
            @Size(max = 512) String description,
            @Size(max = 32) String category,
            @NotBlank @Size(max = 20000) String prompt,
            List<SkillParam> params,
            Boolean enabled) {
    }

    public record UpdateSkillRequest(
            @Size(max = 128) String name,
            @Size(max = 512) String description,
            @Size(max = 32) String category,
            @Size(max = 20000) String prompt,
            List<SkillParam> params,
            Boolean enabled) {
    }

    public record RunSkillRequest(@Size(max = 20000) String input) {
    }

    public record RunSkillResponse(String output, int promptTokens, int completionTokens) {
    }

    public record OverviewView(
            long knowledgeBases,
            long documents,
            long apps,
            long chats,
            long workflows,
            long agents,
            long mcpServers,
            long skills,
            long workflowRuns,
            UsageSummary usage,
            List<AppView> recentApps) {
    }

    /** 应用对话日志：控制台对话页与分享页共用。 */
    public record ChatLogView(
            String id,
            String appId,
            String question,
            String answer,
            String feedback,
            String feedbackComment,
            Instant createdAt) {
    }

    public record ChatFeedbackRequest(@NotBlank String feedback, @Size(max = 500) String comment) {
    }

    /** 工作流触发器：定时（CRON）或 Webhook（公开 token 地址）。 */
    public record TriggerView(
            String id,
            String appId,
            String type,
            String cron,
            String token,
            String hookPath,
            String input,
            boolean enabled,
            Instant lastRunAt,
            Instant createdAt) {
    }

    public record CreateTriggerRequest(
            @NotBlank String type,
            String cron,
            @Size(max = 20000) String input,
            Boolean enabled) {
    }

    public record ReplayRunRequest(String fromNodeId) {
    }

    public record PluginParam(String name, String type, String description, boolean required) {
    }

    /** HTTP 插件：把外部接口包装成可在工作流、Agent 中复用的工具。 */
    public record PluginView(
            String id,
            String name,
            String description,
            String method,
            String url,
            Map<String, String> headers,
            String bodyTemplate,
            List<PluginParam> params,
            boolean enabled,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record CreatePluginRequest(
            @NotBlank @Size(max = 128) String name,
            @Size(max = 512) String description,
            String method,
            @NotBlank @Size(max = 1024) String url,
            Map<String, String> headers,
            @Size(max = 20000) String bodyTemplate,
            List<PluginParam> params,
            Boolean enabled) {
    }

    public record UpdatePluginRequest(
            @Size(max = 128) String name,
            @Size(max = 512) String description,
            String method,
            @Size(max = 1024) String url,
            Map<String, String> headers,
            @Size(max = 20000) String bodyTemplate,
            List<PluginParam> params,
            Boolean enabled) {
    }

    public record InvokePluginRequest(Map<String, Object> arguments) {
    }

    public record InvokePluginResponse(String output, int status) {
    }

    public record ImportOpenApiRequest(@NotBlank String spec) {
    }

    public record ImportOpenApiResponse(int imported, List<PluginView> plugins) {
    }
}
