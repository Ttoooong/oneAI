package com.oneai.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * 认证过滤器的公开路径判定。
 *
 * <p>曾经的实现用 {@code getRequestURI()} 做前缀匹配，容器不规范化这个值，
 * 因此 {@code /api/v1/auth/../knowledge-bases} 会被当成公开接口放行；
 * {@code startsWith("/actuator")} 也会误放行 {@code /actuatorxyz}。
 */
class AuthFilterPathTest {

    private static final AuthFilter FILTER = new AuthFilter(null, null, null);

    /**
     * 模拟容器行为：{@code getRequestURI()} 返回未规范化的原始路径，
     * {@code getServletPath()} 返回规范化后的路径。真实容器正是这样区分两者的。
     */
    private static MockHttpServletRequest request(String rawUri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", rawUri);
        request.setRequestURI(rawUri);
        request.setServletPath(normalize(rawUri));
        return request;
    }

    /** 复刻 Tomcat 的路径规范化：折叠 //、/. 与 /.. 段。 */
    private static String normalize(String uri) {
        int query = uri.indexOf('?');
        String path = query >= 0 ? uri.substring(0, query) : uri;
        boolean absolute = path.startsWith("/");
        java.util.Deque<String> segments = new java.util.ArrayDeque<>();
        for (String segment : path.split("/")) {
            if (segment.isEmpty() || ".".equals(segment)) {
                continue;
            }
            if ("..".equals(segment)) {
                if (!segments.isEmpty()) {
                    segments.removeLast();
                }
                continue;
            }
            segments.addLast(segment);
        }
        StringBuilder sb = new StringBuilder();
        if (absolute) {
            sb.append('/');
        }
        sb.append(String.join("/", segments));
        return sb.isEmpty() ? "/" : sb.toString();
    }

    private static boolean isPublic(String rawUri) {
        return FILTER.shouldNotFilterPublic(request(rawUri));
    }

    @Test
    void 公开认证接口放行() {
        assertThat(isPublic("/api/v1/auth/login")).isTrue();
        assertThat(isPublic("/api/v1/auth/register")).isTrue();
        assertThat(isPublic("/api/v1/auth/forgot-password")).isTrue();
        assertThat(isPublic("/api/v1/auth/oauth/github/authorize-url")).isTrue();
    }

    @Test
    void 公开钩子接口放行() {
        assertThat(isPublic("/api/v1/public/hooks/abc")).isTrue();
    }

    @Test
    void 业务接口不放行() {
        assertThat(isPublic("/api/v1/knowledge-bases")).isFalse();
        assertThat(isPublic("/api/v1/me")).isFalse();
        assertThat(isPublic("/api/v1/studio/apps")).isFalse();
    }

    @Test
    void 相似前缀不放行() {
        // /api/v1/authx 不属于 /api/v1/auth/ 白名单
        assertThat(isPublic("/api/v1/authx/login")).isFalse();
        assertThat(isPublic("/api/v1/publicx/hooks")).isFalse();
        assertThat(isPublic("/actuatorxyz")).isFalse();
    }

    @Test
    void 路径穿越不放行() {
        // 容器会把 .. 规范化掉，最终落到 /api/v1/knowledge-bases，必须要求认证
        assertThat(isPublic("/api/v1/auth/../knowledge-bases")).isFalse();
        assertThat(isPublic("/api/v1/public/../knowledge-bases")).isFalse();
    }

    @Test
    void 健康检查与actuator放行() {
        assertThat(isPublic("/health")).isTrue();
        assertThat(isPublic("/actuator/health")).isTrue();
        assertThat(isPublic("/actuator/info")).isTrue();
    }
}
