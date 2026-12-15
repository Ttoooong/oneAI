package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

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
 * 插件生态：HTTP 插件调用、OpenAPI 导入、工作流插件节点与 Agent /plugin 指令。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PluginFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @LocalServerPort
    private int port;

    @Test
    @SuppressWarnings("unchecked")
    void 插件可被测试调用并用于工作流与Agent() {
        String token = register();
        String healthUrl = "http://localhost:" + port + "/actuator/health";
        Map<String, Object> plugin = post(token, "/api/v1/studio/plugins", Map.of(
                "name", "健康检查", "method", "GET", "url", healthUrl));
        String pluginId = String.valueOf(plugin.get("id"));
        assertThat(plugin.get("type")).isEqualTo("HTTP");

        ResponseEntity<Map> invoked = rest.exchange(
                "/api/v1/studio/plugins/" + pluginId + "/invoke", HttpMethod.POST,
                new HttpEntity<>(Map.of("arguments", Map.of()), headers(token)), Map.class);
        assertThat(invoked.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> result = (Map<String, Object>) invoked.getBody().get("data");
        assertThat(((Number) result.get("status")).intValue()).isEqualTo(200);
        assertThat(String.valueOf(result.get("content"))).contains("UP");

        // OpenAPI 导入：两个 operation 生成两个插件
        String spec = """
                openapi: 3.0.0
                info:
                  title: Demo API
                  version: 1.0.0
                servers:
                  - url: https://api.example.com
                paths:
                  /users/{id}:
                    get:
                      operationId: getUser
                      summary: 查询用户
                  /orders:
                    post:
                      summary: 创建订单
                """;
        ResponseEntity<Map> imported = rest.exchange("/api/v1/studio/plugins/import", HttpMethod.POST,
                new HttpEntity<>(Map.of("spec", spec), headers(token)), Map.class);
        assertThat(imported.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> importResult = (Map<String, Object>) imported.getBody().get("data");
        assertThat(((Number) importResult.get("imported")).intValue()).isEqualTo(2);

        // 工作流插件节点
        Map<String, Object> graph = Map.of(
                "nodes", List.of(
                        Map.of("id", "start", "type", "START", "name", "开始", "x", 0, "y", 0, "config", Map.of()),
                        Map.of("id", "plugin-1", "type", "PLUGIN", "name", "调用插件", "x", 200, "y", 0,
                                "config", Map.of("pluginId", pluginId, "arguments", "{}")),
                        Map.of("id", "answer-1", "type", "ANSWER", "name", "输出", "x", 400, "y", 0,
                                "config", Map.of("template", "{{plugin-1.text}}"))),
                "edges", List.of(
                        Map.of("id", "e1", "source", "start", "target", "plugin-1"),
                        Map.of("id", "e2", "source", "plugin-1", "target", "answer-1")));
        Map<String, Object> workflow = post(token, "/api/v1/studio/apps", Map.of(
                "name", "插件工作流", "type", "WORKFLOW", "config", Map.of("graph", graph)));
        ResponseEntity<Map> run = rest.exchange(
                "/api/v1/studio/apps/" + workflow.get("id") + "/workflow/run",
                HttpMethod.POST, new HttpEntity<>(Map.of("input", "hi"), headers(token)), Map.class);
        assertThat(run.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(String.valueOf(((Map<String, Object>) run.getBody().get("data")).get("output")))
                .contains("UP");

        // Agent 绑定插件后可用 /plugin 指令
        Map<String, Object> agent = post(token, "/api/v1/studio/apps", Map.of(
                "name", "插件助手", "type", "AGENT",
                "config", Map.of("systemPrompt", "你是插件助手", "pluginIds", List.of(pluginId))));
        HttpHeaders streamHeaders = headers(token);
        streamHeaders.setAccept(List.of(MediaType.TEXT_EVENT_STREAM));
        ResponseEntity<String> stream = rest.exchange(
                "/api/v1/studio/apps/" + agent.get("id") + "/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of("message", "/plugin " + pluginId + " {}", "history", List.of()),
                        streamHeaders), String.class);
        assertThat(stream.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stream.getBody()).contains("event:delta");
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
                "email", "plugin-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "插件工作空间"), Map.class);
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
