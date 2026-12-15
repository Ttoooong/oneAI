package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.account.AuthService;
import com.oneai.account.AuthenticatedUser;
import com.oneai.account.OAuthService;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.auth.AuthDtos.AuthView;
import com.oneai.contract.auth.AuthDtos.EmailTokenRequest;
import com.oneai.contract.auth.AuthDtos.LoginRequest;
import com.oneai.contract.auth.AuthDtos.MeView;
import com.oneai.contract.auth.AuthDtos.MessageView;
import com.oneai.contract.auth.AuthDtos.OAuthAuthorizeView;
import com.oneai.contract.auth.AuthDtos.OAuthCallbackRequest;
import com.oneai.contract.auth.AuthDtos.RegisterRequest;
import com.oneai.contract.auth.AuthDtos.ResetPasswordRequest;
import com.oneai.contract.auth.AuthDtos.VerifyEmailRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 注册、登录与当前身份。
 */
@RestController
public class AuthController {

    private final AuthService authService;
    private final OAuthService oauthService;

    public AuthController(AuthService authService, OAuthService oauthService) {
        this.authService = authService;
        this.oauthService = oauthService;
    }

    @PostMapping("/api/v1/auth/register")
    public ApiResult<AuthView> register(@Valid @RequestBody RegisterRequest request,
                                        HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), authService.register(request));
    }

    @PostMapping("/api/v1/auth/login")
    public ApiResult<AuthView> login(@Valid @RequestBody LoginRequest request,
                                     HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), authService.login(request));
    }

    @GetMapping("/api/v1/me")
    public ApiResult<MeView> me(HttpServletRequest servletRequest) {
        AuthenticatedUser principal = AuthContext.current();
        return ApiResult.ok(RequestIds.of(servletRequest),
                authService.me(principal.userId(), principal.tenantId()));
    }

    @PostMapping("/api/v1/auth/email/verify-request")
    public ApiResult<MessageView> requestEmailVerification(@Valid @RequestBody EmailTokenRequest request,
                                                           HttpServletRequest servletRequest) {
        authService.requestEmailVerification(request.email());
        return ApiResult.ok(RequestIds.of(servletRequest),
                new MessageView("如果该邮箱存在，验证邮件已发送"));
    }

    @PostMapping("/api/v1/auth/email/verify")
    public ApiResult<MessageView> verifyEmail(@Valid @RequestBody VerifyEmailRequest request,
                                              HttpServletRequest servletRequest) {
        authService.verifyEmail(request.token());
        return ApiResult.ok(RequestIds.of(servletRequest), new MessageView("邮箱验证成功"));
    }

    @PostMapping("/api/v1/auth/password/forgot")
    public ApiResult<MessageView> forgotPassword(@Valid @RequestBody EmailTokenRequest request,
                                                 HttpServletRequest servletRequest) {
        authService.forgotPassword(request.email());
        return ApiResult.ok(RequestIds.of(servletRequest),
                new MessageView("如果该邮箱存在，重置邮件已发送"));
    }

    @PostMapping("/api/v1/auth/password/reset")
    public ApiResult<MessageView> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
                                                HttpServletRequest servletRequest) {
        authService.resetPassword(request.token(), request.password());
        return ApiResult.ok(RequestIds.of(servletRequest), new MessageView("密码已重置，请重新登录"));
    }

    @GetMapping("/api/v1/auth/oauth/{provider}/authorize")
    public ApiResult<OAuthAuthorizeView> oauthAuthorize(@PathVariable String provider,
                                                        HttpServletRequest servletRequest) {
        String state = UUID.randomUUID().toString().replace("-", "");
        String url = oauthService.authorizeUrl(provider, state);
        return ApiResult.ok(RequestIds.of(servletRequest), new OAuthAuthorizeView(provider, url, true));
    }

    @PostMapping("/api/v1/auth/oauth/{provider}/callback")
    public ApiResult<AuthView> oauthCallback(@PathVariable String provider,
                                             @Valid @RequestBody OAuthCallbackRequest request,
                                             HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                authService.oauthLogin(provider, request.code()));
    }
}
