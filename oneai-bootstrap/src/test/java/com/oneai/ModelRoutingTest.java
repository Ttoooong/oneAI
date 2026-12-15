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
 * 模型目录与路由：别名解析、响应头、跨租户隔离与引用保护。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ModelRoutingTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 路由别名解析到供应商模型并写入响应头() {
        Tenant tenant = register("路由工作空间");
        String providerId = createProvider(tenant.token(), "本地模拟", "fake", null);
        String definitionId = createDefinition(tenant.token(), providerId, "routed-fake", "2", "8");
        String routeId = createRoute(tenant.token(), "smart-alias", definitionId);
        assertThat(routeId).isNotBlank();

        ResponseEntity<Map> response = rest.exchange("/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "model", "smart-alias",
                        "messages", List.of(Map.of("role", "user", "content", "路由你好"))),
                        jsonHeaders(tenant.apiKey())), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("model")).isEqualTo("routed-fake");
        assertThat(response.getHeaders().getFirst("X-OneAI-Model")).isEqualTo("routed-fake");
        Map<String, Object> usage = (Map<String, Object>) response.getBody().get("usage");
        assertThat(((Number) usage.get("prompt_tokens")).intValue()).isPositive();

        ResponseEntity<Map> usageResponse = rest.exchange("/api/v1/usage?windowDays=30",
                HttpMethod.GET, new HttpEntity<>(jsonHeaders(tenant.token())), Map.class);
        Map<String, Object> usageData = (Map<String, Object>) usageResponse.getBody().get("data");
        List<Map<String, Object>> usageItems =
                (List<Map<String, Object>>) usageData.get("items");
        Map<String, Object> routed = usageItems.stream()
                .filter(item -> "routed-fake".equals(item.get("model")))
                .findFirst().orElseThrow();
        assertThat(new java.math.BigDecimal(String.valueOf(routed.get("cost"))))
                .isGreaterThan(java.math.BigDecimal.ZERO);
        assertThat(routed.get("estimated")).isEqualTo(true);
        assertThat(routed.get("requestId")).isNotNull();
        Map<String, Object> summary = (Map<String, Object>) usageData.get("summary");
        assertThat(new java.math.BigDecimal(String.valueOf(summary.get("totalCost"))))
                .isGreaterThan(java.math.BigDecimal.ZERO);

        ResponseEntity<Map> billing = rest.exchange("/api/v1/billing/summary?windowDays=30",
                HttpMethod.GET, new HttpEntity<>(jsonHeaders(tenant.token())), Map.class);
        Map<String, Object> billingData = (Map<String, Object>) billing.getBody().get("data");
        List<Map<String, Object>> modelBills =
                (List<Map<String, Object>>) billingData.get("byModel");
        Map<String, Object> routedBill = modelBills.stream()
                .filter(item -> "routed-fake".equals(item.get("model")))
                .findFirst().orElseThrow();
        assertThat(((Number) routedBill.get("requests")).intValue()).isPositive();
        assertThat(new java.math.BigDecimal(String.valueOf(routedBill.get("cost"))))
                .isGreaterThan(java.math.BigDecimal.ZERO);
        assertThat((List<Map<String, Object>>) billingData.get("byDay")).isNotEmpty();

        ResponseEntity<Map> models = rest.exchange("/v1/models", HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(tenant.apiKey())), Map.class);
        List<Map<String, Object>> data = (List<Map<String, Object>>) models.getBody().get("data");
        assertThat(data).extracting(item -> item.get("id")).contains("smart-alias");

        ResponseEntity<Map> catalog = rest.exchange("/api/v1/models/catalog", HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(tenant.token())), Map.class);
        Map<String, Object> snapshot = (Map<String, Object>) catalog.getBody().get("data");
        assertThat((List<Map<String, Object>>) snapshot.get("providers")).hasSize(1);
        assertThat((List<Map<String, Object>>) snapshot.get("definitions")).hasSize(1);
        assertThat((List<Map<String, Object>>) snapshot.get("routes")).hasSize(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 跨租户看不到路由与供应商配置() {
        Tenant owner = register("拥有者空间");
        String providerId = createProvider(owner.token(), "模拟供应商", "fake", null);
        String definitionId = createDefinition(owner.token(), providerId, "private-model", null, null);
        String routeId = createRoute(owner.token(), "private-alias", definitionId);

        Tenant other = register("旁观者空间");
        ResponseEntity<Map> response = rest.exchange("/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "model", "private-alias",
                        "messages", List.of(Map.of("role", "user", "content", "hi"))),
                        jsonHeaders(other.apiKey())), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("model")).isEqualTo("fake-chat");

        ResponseEntity<Map> update = rest.exchange("/api/v1/models/routes/" + routeId,
                HttpMethod.PUT, new HttpEntity<>(Map.of("alias", "hijack"), jsonHeaders(other.token())),
                Map.class);
        assertThat(update.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<Map> deleteProvider = rest.exchange(
                "/api/v1/models/providers/" + providerId, HttpMethod.DELETE,
                new HttpEntity<>(jsonHeaders(other.token())), Map.class);
        assertThat(deleteProvider.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 被路由引用的模型不允许删除() {
        Tenant tenant = register("引用保护空间");
        String providerId = createProvider(tenant.token(), "引用供应商", "fake", null);
        String definitionId = createDefinition(tenant.token(), providerId, "referenced", null, null);
        createRoute(tenant.token(), "protected-alias", definitionId);

        ResponseEntity<Map> deleteDefinition = rest.exchange(
                "/api/v1/models/definitions/" + definitionId, HttpMethod.DELETE,
                new HttpEntity<>(jsonHeaders(tenant.token())), Map.class);
        assertThat(deleteDefinition.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<Map> deleteProvider = rest.exchange(
                "/api/v1/models/providers/" + providerId, HttpMethod.DELETE,
                new HttpEntity<>(jsonHeaders(tenant.token())), Map.class);
        assertThat(deleteProvider.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void 供应商协议与端点校验生效() {
        Tenant tenant = register("校验空间");

        ResponseEntity<Map> invalidProtocol = rest.exchange("/api/v1/models/providers",
                HttpMethod.POST, new HttpEntity<>(Map.of("name", "x", "protocol", "unknown"),
                        jsonHeaders(tenant.token())), Map.class);
        assertThat(invalidProtocol.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        ResponseEntity<Map> missingBaseUrl = rest.exchange("/api/v1/models/providers",
                HttpMethod.POST, new HttpEntity<>(Map.of("name", "y", "protocol", "openai"),
                        jsonHeaders(tenant.token())), Map.class);
        assertThat(missingBaseUrl.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    private record Tenant(String token, String apiKey) {
    }

    @SuppressWarnings("unchecked")
    private Tenant register(String tenantName) {
        String email = "routing-" + System.nanoTime() + "@example.com";
        ResponseEntity<Map> registered = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "password123", "tenantName", tenantName), Map.class);
        Map<String, Object> auth = (Map<String, Object>) registered.getBody().get("data");
        String token = String.valueOf(auth.get("token"));

        ResponseEntity<Map> created = rest.exchange("/api/v1/api-keys", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "sdk"), jsonHeaders(token)), Map.class);
        Map<String, Object> key = (Map<String, Object>) created.getBody().get("data");
        return new Tenant(token, String.valueOf(key.get("plainKey")));
    }

    private String createProvider(String token, String name, String protocol, String baseUrl) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("name", name);
        body.put("protocol", protocol);
        if (baseUrl != null) {
            body.put("baseUrl", baseUrl);
        }
        ResponseEntity<Map> response = rest.exchange("/api/v1/models/providers", HttpMethod.POST,
                new HttpEntity<>(body, jsonHeaders(token)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return String.valueOf(data(response).get("id"));
    }

    private String createDefinition(String token, String providerId, String modelKey,
                                    String inputPrice, String outputPrice) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("providerId", providerId);
        body.put("modelKey", modelKey);
        body.put("displayName", modelKey);
        body.put("capability", "CHAT");
        if (inputPrice != null) {
            body.put("inputPricePerMillion", new java.math.BigDecimal(inputPrice));
        }
        if (outputPrice != null) {
            body.put("outputPricePerMillion", new java.math.BigDecimal(outputPrice));
        }
        ResponseEntity<Map> response = rest.exchange("/api/v1/models/definitions", HttpMethod.POST,
                new HttpEntity<>(body, jsonHeaders(token)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return String.valueOf(data(response).get("id"));
    }

    private String createRoute(String token, String alias, String definitionId) {
        ResponseEntity<Map> response = rest.exchange("/api/v1/models/routes", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "alias", alias,
                        "strategy", "PRIORITY",
                        "targets", List.of(Map.of("modelId", definitionId, "priority", 1,
                                "weight", 100))), jsonHeaders(token)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return String.valueOf(data(response).get("id"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(ResponseEntity<Map> response) {
        return (Map<String, Object>) response.getBody().get("data");
    }

    private static HttpHeaders jsonHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }
}
