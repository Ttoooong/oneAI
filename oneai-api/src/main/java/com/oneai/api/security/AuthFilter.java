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
            writeError(request, response, HttpServletResponse.SC_UNAUTHORIZED,
                    ApiError.of("UNAUTHORIZED", "未认证或登录已过期"));
            return;
        }
        String token = authorization.substring("Bearer ".length()).strip();
        Optional<AuthenticatedUser> principal = resolve(token);
        if (principal.isEmpty()) {
            writeError(request, response, HttpServletResponse.SC_UNAUTHORIZED,
                    ApiError.of("UNAUTHORIZED", "未认证或登录已过期"));
            return;
        }
        if (!scopeAllowed(principal.get(), request.getRequestURI())) {
            writeError(request, response, HttpServletResponse.SC_FORBIDDEN,
                    ApiError.of("FORBIDDEN", "API Key 无权访问该接口"));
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

    /** API Key 作用域校验：未配置作用域的密钥不限制访问范围。 */
    private static boolean scopeAllowed(AuthenticatedUser user, String path) {
        if (!user.viaApiKey() || user.scopes().isEmpty()) {
            return true;
        }
        String required = requiredScope(path);
        return required == null || user.scopes().contains(required);
    }

    private static String requiredScope(String path) {
        if (path.startsWith("/api/v1/chat") || path.startsWith("/v1/")) {
            return "chat";
        }
        if (path.startsWith("/api/v1/knowledge-bases") || path.startsWith("/api/v1/files")) {
            return "kb";
        }
        if (path.startsWith("/api/v1/studio") || path.equals("/mcp")) {
            return "studio";
        }
        if (path.startsWith("/api/v1/usage") || path.startsWith("/api/v1/api-keys")
                || path.startsWith("/api/v1/tenant")) {
            return "admin";
        }
        return null;
    }

    private void writeError(HttpServletRequest request, HttpServletResponse response, int status,
                            ApiError error) throws IOException {
        Object id = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        String requestId = id == null ? UUID.randomUUID().toString() : id.toString();
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ApiResult<Void> body = ApiResult.fail(requestId, error);
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
