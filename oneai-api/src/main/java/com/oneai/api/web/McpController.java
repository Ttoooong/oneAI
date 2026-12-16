package com.oneai.api.web;

import com.oneai.account.AuditService;
import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.studio.StudioDtos.AggregateToolView;
import com.oneai.contract.studio.StudioDtos.CallMcpToolRequest;
import com.oneai.contract.studio.StudioDtos.CallMcpToolResponse;
import com.oneai.contract.studio.StudioDtos.CreateMcpServerRequest;
import com.oneai.contract.studio.StudioDtos.McpServerView;
import com.oneai.studio.McpService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * MCP Hub API：服务器注册、重新发现工具、健康检查、聚合工具目录、启停与试调用。
 */
@RestController
@RequestMapping("/api/v1/studio/mcp")
public class McpController {

    private final McpService mcpService;
    private final AuditService auditService;

    public McpController(McpService mcpService, AuditService auditService) {
        this.mcpService = mcpService;
        this.auditService = auditService;
    }

    @GetMapping("/servers")
    public ApiResult<List<McpServerView>> servers(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), mcpService.list(AuthContext.tenantId()));
    }

    @PostMapping("/servers")
    public ApiResult<McpServerView> create(@Valid @RequestBody CreateMcpServerRequest request,
                                           HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        McpServerView view = mcpService.create(AuthContext.tenantId(), request);
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), "mcp.create", "mcp_server",
                view.id(), RequestIds.of(servletRequest),
                Map.of("name", view.name(), "status", view.status()));
        return ApiResult.ok(RequestIds.of(servletRequest), view);
    }

    @PostMapping("/servers/{serverId}/refresh")
    public ApiResult<McpServerView> refresh(@PathVariable String serverId, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                mcpService.refresh(AuthContext.tenantId(), serverId));
    }

    /** 批量健康检查：刷新所有启用服务器并返回最新状态。 */
    @PostMapping("/health")
    public ApiResult<List<McpServerView>> health(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                mcpService.healthCheck(AuthContext.tenantId()));
    }

    /** 聚合工具目录：跨服务器统一发现。 */
    @GetMapping("/aggregate/tools")
    public ApiResult<List<AggregateToolView>> aggregateTools(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                mcpService.aggregateTools(AuthContext.tenantId()));
    }

    @PostMapping("/servers/{serverId}/enabled")
    public ApiResult<McpServerView> setEnabled(@PathVariable String serverId,
                                               @RequestParam boolean enabled,
                                               HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                mcpService.setEnabled(AuthContext.tenantId(), serverId, enabled));
    }

    @DeleteMapping("/servers/{serverId}")
    public ApiResult<Void> delete(@PathVariable String serverId, HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        mcpService.delete(AuthContext.tenantId(), serverId);
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), "mcp.delete", "mcp_server",
                serverId, RequestIds.of(servletRequest), Map.of());
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/servers/{serverId}/tools/call")
    public ApiResult<CallMcpToolResponse> call(@PathVariable String serverId,
                                               @Valid @RequestBody CallMcpToolRequest request,
                                               HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                mcpService.callTool(AuthContext.tenantId(), serverId, request.toolName(),
                        request.arguments()));
    }
}
