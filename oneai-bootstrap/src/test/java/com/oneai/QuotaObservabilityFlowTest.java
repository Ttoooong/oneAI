package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/**
 * 商业化与可观测：套餐配额更新、月请求额度限流、指标面板与 Prometheus 端点。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureObservability
@ActiveProfiles("test")
class QuotaObservabilityFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 配额更新后超限请求返回429且指标可查询() {
        String token = register();
        ResponseEntity<Map> quota = rest.exchange("/api/v1/tenant/quota", HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        assertThat(quota.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<String, Object>) quota.getBody().get("data")).get("plan")).isEqualTo("FREE");

        ResponseEntity<Map> updated = rest.exchange("/api/v1/tenant/quota", HttpMethod.PUT,
                new HttpEntity<>(Map.of("plan", "PRO", "monthlyTokens", 100000,
                        "monthlyRequests", 1, "rateLimitPerMinute", 10), headers(token)), Map.class);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<String, Object>) updated.getBody().get("data")).get("plan")).isEqualTo("PRO");

        Map<String, Object> app = post(token, "/api/v1/studio/apps", Map.of(
                "name", "配额助手", "type", "CHAT", "config", Map.of("systemPrompt", "你好")));
        String appId = String.valueOf(app.get("id"));

        ResponseEntity<String> first = completion(token, appId);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 第二次超出租户月请求额度
        ResponseEntity<String> second = completion(token, appId);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        ResponseEntity<Map> metrics = rest.exchange("/api/v1/metrics/overview", HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        assertThat(metrics.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) metrics.getBody().get("data");
        assertThat(((Number) data.get("requestsThisMonth")).longValue()).isGreaterThanOrEqualTo(1);
        assertThat(((Map<String, Object>) data.get("quota")).get("plan")).isEqualTo("PRO");

        ResponseEntity<String> prometheus = rest.getForEntity("/actuator/prometheus", String.class);
        assertThat(prometheus.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(prometheus.getBody()).contains("jvm_memory_used_bytes");
        assertThat(prometheus.getBody()).contains("jvm_memory_used_bytes");
    }

    private ResponseEntity<String> completion(String token, String appId) {
        HttpHeaders headers = headers(token);
        headers.setAccept(List.of(MediaType.TEXT_EVENT_STREAM));
        return rest.exchange("/api/v1/studio/apps/" + appId + "/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of("message", "你好", "history", List.of()), headers), String.class);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> post(String token, String path, Map<String, Object> body) {
        ResponseEntity<Map> response = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers(token)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (Map<String, Object>) response.getBody().get("data");
    }

    @SuppressWarnings("unchecked")
    private String register() {
        ResponseEntity<Map> response = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", "quota-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "配额工作空间"), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return String.valueOf(((Map<String, Object>) response.getBody().get("data")).get("token"));
    }

    private static HttpHeaders headers(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }
}
