package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.account.AuthService;
import com.oneai.account.TenantInviteService;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.auth.AuthDtos.AuthView;
import com.oneai.contract.auth.AuthDtos.CreateInviteRequest;
import com.oneai.contract.auth.AuthDtos.InviteLinkView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 邀请链接管理：管理员创建/查看/撤销，任何登录用户可凭链接加入。
 */
@RestController
@RequestMapping("/api/v1/tenant/invites")
public class TenantInviteController {

    private final TenantInviteService inviteService;
    private final AuthService authService;

    public TenantInviteController(TenantInviteService inviteService, AuthService authService) {
        this.inviteService = inviteService;
        this.authService = authService;
    }

    @GetMapping
    public ApiResult<List<InviteLinkView>> list(HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest), inviteService.list(AuthContext.tenantId()));
    }

    @PostMapping
    public ApiResult<InviteLinkView> create(@Valid @RequestBody(required = false) CreateInviteRequest request,
                                            HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest), inviteService.create(
                AuthContext.tenantId(), AuthContext.userId(), request));
    }

    @DeleteMapping("/{inviteId}")
    public ApiResult<Void> revoke(@PathVariable String inviteId, HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        inviteService.revoke(AuthContext.tenantId(), inviteId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/{token}/accept")
    public ApiResult<AuthView> accept(@PathVariable String token, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                authService.acceptInvite(AuthContext.userId(), token));
    }
}
