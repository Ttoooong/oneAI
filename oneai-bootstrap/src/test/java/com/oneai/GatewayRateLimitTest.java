package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 限流：每分钟 1 次时，第二个请求必须被 429 拒绝并带 Retry-After。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "oneai.gateway.rate-limit.requests-per-minute=1")
@ActiveProfiles("test")
class GatewayRateLimitTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 超过每分钟配额返回429与RetryAfter() {
        String key = createApiKey();
        Map<String, Object> body = Map.of(
                "model", "gpt-4o-mini",
                "messages", List.of(Map.of("role", "user", "content", "第一次")));

        ResponseEntity<Map> first = rest.exchange("/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(body, headers(key)), Map.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> second = rest.exchange("/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(body, headers(key)), Map.class);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(second.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("1");
        Map<String, Object> error = (Map<String, Object>) second.getBody().get("error");
        assertThat(error.get("type")).isEqualTo("rate_limit_error");
    }

    @SuppressWarnings("unchecked")
    private String createApiKey() {
        ResponseEntity<Map> register = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", "limit-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "限流工作空间"), Map.class);
        Map<String, Object> auth = (Map<String, Object>) register.getBody().get("data");
        String token = String.valueOf(auth.get("token"));

        ResponseEntity<Map> created = rest.exchange("/api/v1/api-keys", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "sdk"), headers(token)), Map.class);
        Map<String, Object> keyView = (Map<String, Object>) created.getBody().get("data");
        return String.valueOf(keyView.get("plainKey"));
    }

    private static HttpHeaders headers(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }
}
