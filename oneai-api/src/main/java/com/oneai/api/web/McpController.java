package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.studio.StudioDtos.CallMcpToolRequest;
import com.oneai.contract.studio.StudioDtos.CallMcpToolResponse;
import com.oneai.contract.studio.StudioDtos.CreateMcpServerRequest;
import com.oneai.contract.studio.StudioDtos.McpServerView;
import com.oneai.studio.McpService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * MCP Hub API：服务器注册、重新发现工具、启停、工具试调用。
 */
@RestController
@RequestMapping("/api/v1/studio/mcp")
public class McpController {

    private final McpService mcpService;

    public McpController(McpService mcpService) {
        this.mcpService = mcpService;
    }

    @GetMapping("/servers")
    public ApiResult<List<McpServerView>> servers(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), mcpService.list(AuthContext.tenantId()));
    }

    @PostMapping("/servers")
    public ApiResult<McpServerView> create(@Valid @RequestBody CreateMcpServerRequest request,
                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                mcpService.create(AuthContext.tenantId(), request));
    }

    @PostMapping("/servers/{serverId}/refresh")
    public ApiResult<McpServerView> refresh(@PathVariable String serverId, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                mcpService.refresh(AuthContext.tenantId(), serverId));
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
        mcpService.delete(AuthContext.tenantId(), serverId);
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
