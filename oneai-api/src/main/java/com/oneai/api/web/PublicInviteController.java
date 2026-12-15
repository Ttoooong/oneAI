package com.oneai.api.web;

import com.oneai.account.TenantInviteService;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.auth.AuthDtos.InvitePreviewView;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 邀请链接公开预览：注册页在未登录时展示工作空间与角色。
 */
@RestController
@RequestMapping("/api/v1/public/invites")
public class PublicInviteController {

    private final TenantInviteService inviteService;

    public PublicInviteController(TenantInviteService inviteService) {
        this.inviteService = inviteService;
    }

    @GetMapping("/{token}")
    public ApiResult<InvitePreviewView> preview(@PathVariable String token,
                                                HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), inviteService.preview(token));
    }
}
