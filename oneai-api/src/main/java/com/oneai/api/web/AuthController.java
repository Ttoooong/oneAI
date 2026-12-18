package com.oneai.api.web;

import com.oneai.account.AccountSecurityService;
import com.oneai.account.AuthContext;
import com.oneai.account.AuthService;
import com.oneai.account.AuthRateLimiter;
import com.oneai.account.AuthenticatedUser;
import com.oneai.account.OAuthService;
import com.oneai.account.WorkspaceService;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.auth.AuthDtos.AuthView;
import com.oneai.contract.auth.AuthDtos.ForgotPasswordRequest;
import com.oneai.contract.auth.AuthDtos.LoginRequest;
import com.oneai.contract.auth.AuthDtos.MeView;
import com.oneai.contract.auth.AuthDtos.MessageView;
import com.oneai.contract.auth.AuthDtos.OAuthCallbackRequest;
import com.oneai.contract.auth.AuthDtos.OAuthUrlView;
import com.oneai.contract.auth.AuthDtos.RegisterRequest;
import com.oneai.contract.auth.AuthDtos.ResetPasswordRequest;
import com.oneai.contract.auth.AuthDtos.VerifyEmailRequest;
import com.oneai.contract.tenant.TenantDtos.InvitePreviewView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 注册、登录、邮箱验证、找回密码、第三方登录与邀请预览。
 *
 * <p>{@code /api/v1/auth/**} 不经过认证过滤器，因此这里只能放不需要登录态的接口；
 * 接受邀请需要登录，放在 {@code /api/v1/tenant/invites/{token}/accept}。
 */
@RestController
public class AuthController {

    private final AuthService authService;
    private final AccountSecurityService accountSecurityService;
    private final WorkspaceService workspaceService;
    private final OAuthService oauthService;
    private final AuthRateLimiter rateLimiter;

    public AuthController(AuthService authService, AccountSecurityService accountSecurityService,
                          WorkspaceService workspaceService, OAuthService oauthService,
                          AuthRateLimiter rateLimiter) {
        this.authService = authService;
        this.accountSecurityService = accountSecurityService;
        this.workspaceService = workspaceService;
        this.oauthService = oauthService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/api/v1/auth/register")
    public ApiResult<AuthView> register(@Valid @RequestBody RegisterRequest request,
                                        HttpServletRequest servletRequest) {
        rateLimiter.checkIp(clientIp(servletRequest));
        return ApiResult.ok(RequestIds.of(servletRequest), authService.register(request));
    }

    @PostMapping("/api/v1/auth/login")
    public ApiResult<AuthView> login(@Valid @RequestBody LoginRequest request,
                                     HttpServletRequest servletRequest) {
        rateLimiter.checkIp(clientIp(servletRequest));
        return ApiResult.ok(RequestIds.of(servletRequest), authService.login(request));
    }

    @PostMapping("/api/v1/auth/forgot-password")
    public ApiResult<MessageView> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request,
                                                 HttpServletRequest servletRequest) {
        rateLimiter.checkIp(clientIp(servletRequest));
        accountSecurityService.requestPasswordReset(request.email());
        return ApiResult.ok(RequestIds.of(servletRequest),
                new MessageView("如果该邮箱存在，重置链接已发送，请注意查收"));
    }

    @PostMapping("/api/v1/auth/reset-password")
    public ApiResult<MessageView> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
                                                HttpServletRequest servletRequest) {
        accountSecurityService.resetPassword(request.token(), request.password());
        return ApiResult.ok(RequestIds.of(servletRequest), new MessageView("密码已重置，请重新登录"));
    }

    @PostMapping("/api/v1/auth/verify-email")
    public ApiResult<MessageView> verifyEmail(@Valid @RequestBody VerifyEmailRequest request,
                                              HttpServletRequest servletRequest) {
        accountSecurityService.verifyEmail(request.token());
        return ApiResult.ok(RequestIds.of(servletRequest), new MessageView("邮箱验证成功"));
    }

    @GetMapping("/api/v1/auth/oauth/providers")
    public ApiResult<List<String>> providers(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), oauthService.available());
    }

    @GetMapping("/api/v1/auth/oauth/{provider}/authorize-url")
    public ApiResult<OAuthUrlView> authorizeUrl(@PathVariable String provider,
                                                HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), oauthService.authorizeUrl(provider));
    }

    @PostMapping("/api/v1/auth/oauth/{provider}/callback")
    public ApiResult<AuthView> oauthCallback(@PathVariable String provider,
                                             @Valid @RequestBody OAuthCallbackRequest request,
                                             HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                oauthService.callback(provider, request.code(), request.state()));
    }

    /** 公开邀请预览：注册页据此展示将加入的工作空间。 */
    @GetMapping("/api/v1/auth/invites/{token}")
    public ApiResult<InvitePreviewView> invitePreview(@PathVariable String token,
                                                      HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), workspaceService.preview(token));
    }

    @GetMapping("/api/v1/me")
    public ApiResult<MeView> me(HttpServletRequest servletRequest) {
        AuthenticatedUser principal = AuthContext.current();
        return ApiResult.ok(RequestIds.of(servletRequest),
                authService.me(principal.userId(), principal.tenantId()));
    }

    /**
     * 取客户端 IP 用于限流。
     *
     * <p>用 {@code getRemoteAddr()}（TCP 对端）而不是 {@code X-Forwarded-For}：
     * 后者由客户端自行填写，直接拿来限流等于让攻击者随便换一个头就能绕过。
     * 反向代理场景下所有请求会共用代理 IP 的额度，这是偏保守的失败方式；
     * 真正的撞库防护由按账号计数的维度承担。
     */
    private static String clientIp(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        return address == null || address.isBlank() ? "unknown" : address;
    }
}
