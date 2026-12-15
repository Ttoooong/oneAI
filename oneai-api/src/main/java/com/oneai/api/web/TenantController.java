package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.account.QuotaService;
import com.oneai.account.WorkspaceService;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.auth.AuthDtos.AuthView;
import com.oneai.contract.tenant.TenantDtos.CreateInviteRequest;
import com.oneai.contract.tenant.TenantDtos.InviteView;
import com.oneai.contract.tenant.TenantDtos.QuotaView;
import com.oneai.contract.tenant.TenantDtos.UpdateQuotaRequest;
import com.oneai.contract.tenant.TenantDtos.WorkspaceView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作空间 API：切换、邀请链接、配额。
 */
@RestController
@RequestMapping("/api/v1/tenant")
public class TenantController {

    private final WorkspaceService workspaceService;
    private final QuotaService quotaService;

    public TenantController(WorkspaceService workspaceService, QuotaService quotaService) {
        this.workspaceService = workspaceService;
        this.quotaService = quotaService;
    }

    @GetMapping("/workspaces")
    public ApiResult<List<WorkspaceView>> workspaces(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                workspaceService.workspaces(AuthContext.userId(), AuthContext.tenantId()));
    }

    /** 切换工作空间：返回新租户的登录态，前端替换 token 后刷新页面。 */
    @PostMapping("/switch")
    public ApiResult<AuthView> switchTenant(@RequestParam String tenantId,
                                            HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                workspaceService.switchTenant(AuthContext.userId(), tenantId));
    }

    @GetMapping("/invites")
    public ApiResult<List<InviteView>> invites(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                workspaceService.listInvites(AuthContext.tenantId(), AuthContext.userId()));
    }

    @PostMapping("/invites")
    public ApiResult<InviteView> createInvite(@Valid @RequestBody CreateInviteRequest request,
                                              HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                workspaceService.createInvite(AuthContext.tenantId(), AuthContext.userId(), request));
    }

    @DeleteMapping("/invites/{inviteId}")
    public ApiResult<Void> revokeInvite(@PathVariable String inviteId, HttpServletRequest servletRequest) {
        workspaceService.revokeInvite(AuthContext.tenantId(), AuthContext.userId(), inviteId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/invites/{token}/accept")
    public ApiResult<AuthView> acceptInvite(@PathVariable String token, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                workspaceService.accept(AuthContext.userId(), token));
    }

    @GetMapping("/quota")
    public ApiResult<QuotaView> quota(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), quotaService.snapshot(AuthContext.tenantId()));
    }

    @PutMapping("/quota")
    public ApiResult<QuotaView> updateQuota(@RequestBody UpdateQuotaRequest request,
                                            HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                quotaService.update(AuthContext.tenantId(), AuthContext.userId(), request));
    }
}
