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
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.server.RequestPath;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ServletRequestPathUtils;

/**
 * 认证过滤器：支持 JWT 登录态与 {@code oai_} 前缀的开放 API Key。
 */
public class AuthFilter extends OncePerRequestFilter {

    private static final String API_KEY_PREFIX = "oai_";

    /**
     * 无需认证的路径前缀（按路径段边界匹配）。
     *
     * <p>只列出确实需要匿名访问的公开接口前缀；白名单越宽，未授权访问面越大。
     */
    private static final List<String> PUBLIC_PREFIXES = List.of(
            "/api/v1/auth/",
            "/api/v1/public/");

    /** 精确匹配的免认证路径。 */
    private static final Set<String> PUBLIC_PATHS = Set.of(
            "/health");

    /** 同样按段边界匹配的 actuator 前缀。 */
    private static final List<String> ACTUATOR_PREFIXES = List.of(
            "/actuator");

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
        // getRequestURI() 返回的是容器未规范化的原始路径，
        // 而 DispatcherServlet 按规范化后的路径分发。若直接用原始路径做前缀判断，
        // /api/v1/auth/../knowledge-bases 这类请求会被当成公开接口放行。
        // 这里用 Spring 解析好的路径，保证与分发逻辑看到的是同一个字符串。
        String path = resolvedPath(request);
        if (path == null) {
            return false;
        }
        // 路径里还带 . 或 .. 段时不做免认证判断：这类请求的分发结果不确定，
        // 一律要求认证，绝不放行。
        if (hasDotSegment(path)) {
            return false;
        }
        if (PUBLIC_PATHS.contains(path)) {
            return true;
        }
        return matchesPrefix(path, PUBLIC_PREFIXES) || matchesPrefix(path, ACTUATOR_PREFIXES);
    }

    /** 供测试直接判定路径是否属于免认证范围。 */
    boolean shouldNotFilterPublic(HttpServletRequest request) {
        return shouldNotFilter(request);
    }

    /**
     * 取与 DispatcherServlet 一致的路径。
     *
     * <p>优先用 Spring 已解析缓存的 RequestPath；尚未解析时自行解析一次，
     * 避免依赖过滤器与 Spring 内部过滤器的注册顺序。
     *
     * <p>无论走哪条路径，最后都过一遍 {@link #rejectTraversal}：
     * Spring 的 PathPattern 并不解析 {@code ..} 段，只靠模式匹配不能防住路径穿越。
     */
    private static String resolvedPath(HttpServletRequest request) {
        String path = null;
        try {
            RequestPath requestPath = ServletRequestPathUtils.getParsedRequestPath(request);
            path = requestPath.pathWithinApplication().value();
        } catch (IllegalStateException | IllegalArgumentException ex) {
            // 尚未解析，尝试自己解析一次
            try {
                RequestPath requestPath = ServletRequestPathUtils.parseAndCache(request);
                path = requestPath.pathWithinApplication().value();
            } catch (IllegalStateException | IllegalArgumentException ex2) {
                // 解析失败，退回 servlet 容器提供的规范化路径
                path = request.getServletPath();
                if (path == null || path.isEmpty()) {
                    path = request.getRequestURI();
                }
            }
        }
        return normalize(path);
    }

    /**
     * 路径里出现 {@code .} 或 {@code ..} 段就拒绝。
     *
     * <p>Servlet 容器在分发前会把这些段折叠掉，所以到达这里时它们通常已被清理；
     * 但过滤器与分发器读的是不同的字符串，这里再挡一次，避免两边判断不一致。
     */
    private static boolean hasDotSegment(String path) {
        for (String segment : path.split("/")) {
            if (".".equals(segment) || "..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    /** 去掉末尾斜杠，保证 /api/v1/auth 与 /api/v1/auth/ 判定一致。 */
    private static String normalize(String path) {
        if (path == null || path.isEmpty()) {
            return "";
        }
        String value = path;
        if (value.length() > 1 && value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    /**
     * 按路径段边界匹配前缀。
     *
     * <p>{@code /api/v1/auth} 与 {@code /api/v1/authx} 只差一个字符，
     * 用 startsWith 判断会把后者一并放行；这里要求前缀后面紧跟 {@code /} 或字符串结束。
     *
     * <p>前缀本身可以带结尾斜杠，比较时先去掉，避免出现 {@code //} 的错误匹配。
     */
    private static boolean matchesPrefix(String path, List<String> prefixes) {
        for (String raw : prefixes) {
            String prefix = raw.endsWith("/") && raw.length() > 1
                    ? raw.substring(0, raw.length() - 1) : raw;
            if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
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
