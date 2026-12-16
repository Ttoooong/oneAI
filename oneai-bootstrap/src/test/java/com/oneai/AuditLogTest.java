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

/**
 * 审计与追踪：管理写操作留痕、网关调用带 requestId、租户隔离。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AuditLogTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 管理写操作写入审计且requestId与响应头一致() {
        Tenant tenant = register("审计工作空间");

        HttpHeaders headers = jsonHeaders(tenant.token());
        ResponseEntity<Map> created = rest.exchange("/api/v1/api-keys", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "审计Key"), headers), Map.class);
        String responseRequestId = created.getHeaders().getFirst("X-Request-Id");
        assertThat(responseRequestId).isNotBlank();

        ResponseEntity<Map> audit = rest.exchange("/api/v1/audit?limit=50", HttpMethod.GET,
                new HttpEntity<>(headers), Map.class);
        assertThat(audit.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) audit.getBody().get("data");
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");

        Map<String, Object> apiKeyAudit = items.stream()
                .filter(item -> "apikey.create".equals(item.get("action")))
                .filter(item -> String.valueOf(item.get("detail")).contains("审计Key"))
                .findFirst().orElseThrow();
        assertThat(apiKeyAudit.get("requestId")).isEqualTo(responseRequestId);
        assertThat(apiKeyAudit.get("resource")).isEqualTo("api_key");
        assertThat(String.valueOf(apiKeyAudit.get("detail"))).contains("审计Key").doesNotContain("oai_");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 网关调用回显XOneAIRequestId并写入审计() {
        Tenant tenant = register("网关审计空间");
        String traceId = "trace-" + System.nanoTime();

        HttpHeaders headers = jsonHeaders(tenant.apiKey());
        headers.set("X-Request-Id", traceId);
        ResponseEntity<Map> chat = rest.exchange("/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "model", "gpt-4o-mini",
                        "messages", List.of(Map.of("role", "user", "content", "审计追踪"))),
                        headers), Map.class);

        assertThat(chat.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(chat.getHeaders().getFirst("X-OneAI-Request-Id")).isEqualTo(traceId);

        ResponseEntity<Map> audit = rest.exchange("/api/v1/audit?limit=100", HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(tenant.token())), Map.class);
        Map<String, Object> data = (Map<String, Object>) audit.getBody().get("data");
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");

        Map<String, Object> chatAudit = items.stream()
                .filter(item -> "gateway.chat".equals(item.get("action")))
                .findFirst().orElseThrow();
        assertThat(chatAudit.get("requestId")).isEqualTo(traceId);
        assertThat(String.valueOf(chatAudit.get("detail"))).contains("promptTokens");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 审计日志按租户隔离() {
        Tenant first = register("隔离甲");
        rest.exchange("/api/v1/api-keys", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "甲Key"), jsonHeaders(first.token())), Map.class);

        Tenant second = register("隔离乙");
        ResponseEntity<Map> audit = rest.exchange("/api/v1/audit?limit=100", HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(second.token())), Map.class);
        Map<String, Object> data = (Map<String, Object>) audit.getBody().get("data");
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");

        assertThat(items).extracting(item -> String.valueOf(item.get("detail")))
                .noneMatch(detail -> detail.contains("甲Key"));
    }

    private record Tenant(String token, String apiKey) {
    }

    @SuppressWarnings("unchecked")
    private Tenant register(String tenantName) {
        String email = "audit-" + System.nanoTime() + "@example.com";
        ResponseEntity<Map> registered = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "password123", "tenantName", tenantName), Map.class);
        Map<String, Object> auth = (Map<String, Object>) registered.getBody().get("data");
        String token = String.valueOf(auth.get("token"));

        ResponseEntity<Map> created = rest.exchange("/api/v1/api-keys", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "sdk"), jsonHeaders(token)), Map.class);
        Map<String, Object> key = (Map<String, Object>) created.getBody().get("data");
        return new Tenant(token, String.valueOf(key.get("plainKey")));
    }

    private static HttpHeaders jsonHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }
}
