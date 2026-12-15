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
 * 工作流版本发布、回滚与单节点调试。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WorkflowVersionTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 发布回滚与单节点调试() {
        String token = register();
        Map<String, Object> app = post(token, "/api/v1/studio/apps", Map.of(
                "name", "版本工作流", "type", "WORKFLOW", "config", graph("v1 版本")));
        String appId = String.valueOf(app.get("id"));

        Map<String, Object> v1 = post(token, "/api/v1/studio/apps/" + appId + "/versions",
                Map.of("note", "首版"));
        assertThat(((Number) v1.get("version")).intValue()).isEqualTo(1);

        rest.exchange("/api/v1/studio/apps/" + appId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("config", graph("v2 版本")), headers(token)), Map.class);
        Map<String, Object> v2 = post(token, "/api/v1/studio/apps/" + appId + "/versions",
                Map.of("note", "二版"));
        assertThat(((Number) v2.get("version")).intValue()).isEqualTo(2);

        ResponseEntity<Map> versions = rest.exchange("/api/v1/studio/apps/" + appId + "/versions",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> list = (List<Map<String, Object>>) versions.getBody().get("data");
        assertThat(list).hasSize(2);
        assertThat(((Number) list.get(0).get("version")).intValue()).isEqualTo(2);

        ResponseEntity<Map> restored = rest.exchange(
                "/api/v1/studio/apps/" + appId + "/versions/" + v1.get("id") + "/restore",
                HttpMethod.POST, new HttpEntity<>(headers(token)), Map.class);
        Map<String, Object> restoredApp = (Map<String, Object>) restored.getBody().get("data");
        assertThat(configName(restoredApp)).isEqualTo("v1 版本");

        // 回滚会为回滚前的画布自动打一个快照，因此版本数变为 3
        ResponseEntity<Map> afterRestore = rest.exchange("/api/v1/studio/apps/" + appId + "/versions",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        assertThat((List<Map<String, Object>>) afterRestore.getBody().get("data")).hasSize(3);

        ResponseEntity<Map> debug = rest.exchange("/api/v1/studio/apps/" + appId + "/workflow/debug",
                HttpMethod.POST, new HttpEntity<>(Map.of("nodeId", "start", "input", "你好"),
                        headers(token)), Map.class);
        Map<String, Object> debugData = (Map<String, Object>) debug.getBody().get("data");
        assertThat(debugData.get("nodeType")).isEqualTo("START");
        assertThat(debugData.get("output")).isEqualTo("你好");
    }

    private static Map<String, Object> graph(String name) {
        return Map.of("graph", Map.of(
                "nodes", List.of(Map.of("id", "start", "type", "START", "name", name,
                        "x", 40, "y", 40, "config", Map.of())),
                "edges", List.of()));
    }

    @SuppressWarnings("unchecked")
    private static String configName(Map<String, Object> app) {
        Map<String, Object> config = (Map<String, Object>) app.get("config");
        Map<String, Object> graph = (Map<String, Object>) config.get("graph");
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) graph.get("nodes");
        return String.valueOf(nodes.get(0).get("name"));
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
                "email", "version-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "版本工作空间"), Map.class);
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
