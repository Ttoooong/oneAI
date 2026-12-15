package com.oneai.contract.studio;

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

    public record UpdateAppRequest(
            @Size(max = 128) String name,
            @Size(max = 512) String description,
            String icon,
            Boolean published,
            Map<String, Object> config) {
    }

    /** 分享管理视图。密码只在服务端保存摘要，不会回传。 */
    public record AppShareView(
            String id,
            String appId,
            String name,
            String token,
            boolean enabled,
            boolean requirePassword,
            Instant expiresAt,
            long accessCount,
            Instant lastAccessAt,
            Instant createdAt) {
    }

    public record CreateAppShareRequest(
            @Size(max = 128) String name,
            @Size(max = 64) String password,
            Instant expiresAt) {
    }

    public record UpdateAppShareRequest(
            @Size(max = 128) String name,
            String password,
            Boolean enabled,
            Instant expiresAt) {
    }

    /** 公开分享页的应用信息，不包含任何内部配置与租户标识。 */
    public record PublicShareView(
            String appName,
            String appType,
            String icon,
            String description,
            String openingMessage,
            boolean requirePassword) {
    }

    public record PublicChatRequest(
            @NotBlank @Size(max = 20000) String message,
            List<AgentChatMessage> history) {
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

    /** 工作流版本：发布时保存当前画布快照。 */
    public record WorkflowVersionView(
            String id,
            String appId,
            int version,
            String note,
            String createdBy,
            Instant createdAt) {
    }

    public record PublishWorkflowRequest(@Size(max = 200) String note) {
    }

    public record WorkflowDebugView(
            String nodeId,
            String nodeType,
            String nodeName,
            String output,
            Map<String, String> vars,
            int durationMs) {
    }

    public record DebugNodeRequest(
            @NotBlank String nodeId,
            @Size(max = 20000) String input) {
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
            Instant createdAt) {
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
            Instant createdAt,
            Instant updatedAt) {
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

    /** 工作流触发器视图。Webhook 地址由前端拼接 {@code /api/v1/public/hooks/{token}}。 */
    public record WorkflowTriggerView(
            String id,
            String appId,
            String type,
            String name,
            Integer intervalMinutes,
            String token,
            String input,
            boolean enabled,
            Instant lastRunAt,
            String lastStatus,
            String lastError,
            Instant createdAt) {
    }

    public record CreateWorkflowTriggerRequest(
            @NotBlank String type,
            @Size(max = 128) String name,
            Integer intervalMinutes,
            @Size(max = 4000) String input,
            Boolean enabled) {
    }

    public record UpdateWorkflowTriggerRequest(
            @Size(max = 128) String name,
            Integer intervalMinutes,
            @Size(max = 4000) String input,
            Boolean enabled) {
    }

    public record OverviewView(            long knowledgeBases,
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
}
