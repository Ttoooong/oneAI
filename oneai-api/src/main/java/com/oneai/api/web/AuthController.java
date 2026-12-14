package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.account.AuthService;
import com.oneai.account.AuthenticatedUser;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.auth.AuthDtos.AuthView;
import com.oneai.contract.auth.AuthDtos.LoginRequest;
import com.oneai.contract.auth.AuthDtos.MeView;
import com.oneai.contract.auth.AuthDtos.RegisterRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 注册、登录与当前身份。
 */
@RestController
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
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
}
