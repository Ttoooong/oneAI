package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/**
 * M3：技能版本发布、MCP 健康检查/聚合工具、工具级配额。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SkillAndMcpTest {

    @Autowired
    private TestRestTemplate rest;

    @LocalServerPort
    private int port;

    @Test
    @SuppressWarnings("unchecked")
    void 技能发布生成版本并在列表中回显() {
        String token = register("技能版本空间");

        Map<String, Object> createBody = new HashMap<>();
        createBody.put("name", "版本测试技能");
        createBody.put("prompt", "第一版提示词");
        createBody.put("params", List.of(Map.of("name", "text", "type", "string",
                "description", "输入", "required", true)));
        ResponseEntity<Map> created = rest.exchange("/api/v1/studio/skills", HttpMethod.POST,
                new HttpEntity<>(createBody, jsonHeaders(token)), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        String skillId = String.valueOf(data(created).get("id"));

        ResponseEntity<Map> publishV1 = rest.exchange("/api/v1/studio/skills/" + skillId + "/publish",
                HttpMethod.POST, new HttpEntity<>(Map.of("changelog", "首个版本"), jsonHeaders(token)),
                Map.class);
        assertThat(publishV1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) data(publishV1).get("version")).intValue()).isEqualTo(1);

        rest.exchange("/api/v1/studio/skills/" + skillId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("prompt", "第二版提示词"), jsonHeaders(token)), Map.class);
        ResponseEntity<Map> publishV2 = rest.exchange("/api/v1/studio/skills/" + skillId + "/publish",
                HttpMethod.POST, new HttpEntity<>(Map.of("changelog", "调整措辞"), jsonHeaders(token)),
                Map.class);
        assertThat(((Number) data(publishV2).get("version")).intValue()).isEqualTo(2);

        ResponseEntity<Map> versions = rest.exchange("/api/v1/studio/skills/" + skillId + "/versions",
                HttpMethod.GET, new HttpEntity<>(jsonHeaders(token)), Map.class);
        List<Map<String, Object>> versionItems = (List<Map<String, Object>>) versions.getBody().get("data");
        assertThat(versionItems).hasSize(2);
        assertThat(((Number) versionItems.get(0).get("version")).intValue()).isEqualTo(2);
        assertThat(String.valueOf(versionItems.get(0).get("prompt"))).isEqualTo("第二版提示词");

        ResponseEntity<Map> skills = rest.exchange("/api/v1/studio/skills", HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(token)), Map.class);
        List<Map<String, Object>> skillItems = (List<Map<String, Object>>) skills.getBody().get("data");
        Map<String, Object> published = skillItems.stream()
                .filter(item -> skillId.equals(item.get("id"))).findFirst().orElseThrow();
        assertThat(((Number) published.get("publishedVersion")).intValue()).isEqualTo(2);

        ResponseEntity<Map> audit = rest.exchange("/api/v1/audit?limit=100", HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(token)), Map.class);
        Map<String, Object> auditData = (Map<String, Object>) audit.getBody().get("data");
        assertThat((List<Map<String, Object>>) auditData.get("items"))
                .extracting(item -> item.get("action")).contains("skill.publish");
    }

    @Test
    @SuppressWarnings("unchecked")
    void MCP健康检查聚合工具与工具级配额生效() {
        String token = register("MCP 空间");

        Map<String, Object> body = new HashMap<>();
        body.put("name", "内置 MCP");
        body.put("endpoint", "http://localhost:" + port + "/mcp");
        body.put("transport", "HTTP");
        body.put("headers", Map.of("Authorization", "Bearer secret-token"));
        ResponseEntity<Map> created = rest.exchange("/api/v1/studio/mcp/servers", HttpMethod.POST,
                new HttpEntity<>(body, jsonHeaders(token)), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> server = data(created);
        String serverId = String.valueOf(server.get("id"));
        assertThat(server.get("status")).isEqualTo("CONNECTED");
        assertThat((List<Map<String, Object>>) server.get("tools")).isNotEmpty();
        Map<String, Object> headers = (Map<String, Object>) server.get("headers");
        assertThat(headers.get("Authorization")).isEqualTo("******");

        ResponseEntity<Map> aggregate = rest.exchange("/api/v1/studio/mcp/aggregate/tools",
                HttpMethod.GET, new HttpEntity<>(jsonHeaders(token)), Map.class);
        List<Map<String, Object>> tools = (List<Map<String, Object>>) aggregate.getBody().get("data");
        assertThat(tools).extracting(tool -> tool.get("name")).contains("calculator", "now");

        ResponseEntity<Map> health = rest.exchange("/api/v1/studio/mcp/health", HttpMethod.POST,
                new HttpEntity<>(jsonHeaders(token)), Map.class);
        List<Map<String, Object>> servers = (List<Map<String, Object>>) health.getBody().get("data");
        assertThat(servers).allMatch(item -> "CONNECTED".equals(item.get("status")));

        ResponseEntity<Map> quota = rest.exchange("/api/v1/studio/quotas", HttpMethod.POST,
                new HttpEntity<>(Map.of("scope", "TOOL", "target", "now", "limitPerMinute", 1),
                        jsonHeaders(token)), Map.class);
        assertThat(quota.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> firstCall = rest.exchange(
                "/api/v1/studio/mcp/servers/" + serverId + "/tools/call", HttpMethod.POST,
                new HttpEntity<>(Map.of("toolName", "now", "arguments", Map.of()), jsonHeaders(token)),
                Map.class);
        assertThat(firstCall.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> secondCall = rest.exchange(
                "/api/v1/studio/mcp/servers/" + serverId + "/tools/call", HttpMethod.POST,
                new HttpEntity<>(Map.of("toolName", "now", "arguments", Map.of()), jsonHeaders(token)),
                Map.class);
        assertThat(secondCall.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        ResponseEntity<Map> otherTool = rest.exchange(
                "/api/v1/studio/mcp/servers/" + serverId + "/tools/call", HttpMethod.POST,
                new HttpEntity<>(Map.of("toolName", "uuid", "arguments", Map.of()), jsonHeaders(token)),
                Map.class);
        assertThat(otherTool.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @SuppressWarnings("unchecked")
    private String register(String tenantName) {
        String email = "m3-" + System.nanoTime() + "@example.com";
        ResponseEntity<Map> registered = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "password123", "tenantName", tenantName), Map.class);
        Map<String, Object> auth = (Map<String, Object>) registered.getBody().get("data");
        return String.valueOf(auth.get("token"));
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
