package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.account.TenantMemberService;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.auth.AuthDtos.InviteMemberRequest;
import com.oneai.contract.auth.AuthDtos.MemberView;
import com.oneai.contract.auth.AuthDtos.UpdateMemberRoleRequest;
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
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作空间成员与角色。除查看外均要求管理员权限。
 */
@RestController
@RequestMapping("/api/v1/tenant/members")
public class TenantMemberController {

    private final TenantMemberService memberService;

    public TenantMemberController(TenantMemberService memberService) {
        this.memberService = memberService;
    }

    @GetMapping
    public ApiResult<List<MemberView>> list(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), memberService.list(AuthContext.tenantId()));
    }

    @PostMapping
    public ApiResult<MemberView> invite(@Valid @RequestBody InviteMemberRequest request,
                                        HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                memberService.invite(AuthContext.tenantId(), request));
    }

    @PutMapping("/{memberId}")
    public ApiResult<MemberView> changeRole(@PathVariable String memberId,
                                            @Valid @RequestBody UpdateMemberRoleRequest request,
                                            HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                memberService.changeRole(AuthContext.tenantId(), memberId, request.role()));
    }

    @DeleteMapping("/{memberId}")
    public ApiResult<Void> remove(@PathVariable String memberId, HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        memberService.remove(AuthContext.tenantId(), memberId, AuthContext.userId());
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }
}
