package com.oneai.api.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.account.ApiKeyService;
import com.oneai.account.AuthContext;
import com.oneai.account.AuthenticatedUser;
import com.oneai.account.JwtService;
import com.oneai.common.api.ApiError;
import com.oneai.common.api.ApiResult;
import com.oneai.common.web.RequestIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 认证过滤器：支持 JWT 登录态与 {@code oai_} 前缀的开放 API Key。
 */
public class AuthFilter extends OncePerRequestFilter {

    private static final String API_KEY_PREFIX = "oai_";

    private final JwtService jwtService;
    private final ApiKeyService apiKeyService;
    private final ObjectMapper objectMapper;

    public AuthFilter(JwtService jwtService, ApiKeyService apiKeyService, ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.apiKeyService = apiKeyService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        return path.startsWith("/api/v1/auth/")
                // 分享页与嵌入脚本凭 token 访问，不需要登录态
                || path.startsWith("/api/v1/public/")
                || path.equals("/health")
                || path.startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            unauthorized(request, response);
            return;
        }
        String token = authorization.substring("Bearer ".length()).strip();
        Optional<AuthenticatedUser> principal = resolve(token);
        if (principal.isEmpty()) {
            unauthorized(request, response);
            return;
        }
        AuthContext.set(principal.get());
        try {
            filterChain.doFilter(request, response);
        } finally {
            AuthContext.clear();
        }
    }

    private Optional<AuthenticatedUser> resolve(String token) {
        if (token.startsWith(API_KEY_PREFIX)) {
            return apiKeyService.authenticate(token);
        }
        try {
            return Optional.of(jwtService.parse(token));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    private void unauthorized(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Object id = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        String requestId = id == null ? UUID.randomUUID().toString() : id.toString();
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ApiResult<Void> body = ApiResult.fail(requestId,
                ApiError.of("UNAUTHORIZED", "未认证或登录已过期"));
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
