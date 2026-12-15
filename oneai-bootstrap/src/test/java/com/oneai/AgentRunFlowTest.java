package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/**
 * Agent 轨迹端到端：ReAct 运行 → 轨迹落库 → 历史查询 → 跨租户不可见。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(ReActTestConfig.class)
class AgentRunFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 运行轨迹落库并可查询且跨租户不可见() {
        String token = register();
        Map<String, Object> app = post(token, "/api/v1/studio/apps", Map.of(
                "name", "轨迹 Agent", "type", "AGENT",
                "config", Map.of("systemPrompt", "你是助手")));
        String appId = String.valueOf(app.get("id"));

        ResponseEntity<Map> run = rest.exchange("/api/v1/studio/apps/" + appId + "/agent/run",
                HttpMethod.POST, new HttpEntity<>(Map.of("message", "帮我处理一下", "history", List.of()),
                        headers(token)), Map.class);
        assertThat(run.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) run.getBody().get("data");
        String runId = String.valueOf(data.get("runId"));
        assertThat(runId).isNotBlank();
        assertThat(data.get("output")).isEqualTo("已处理完成");

        List<Map<String, Object>> steps = (List<Map<String, Object>>) data.get("steps");
        assertThat(steps).extracting(step -> step.get("type"))
                .containsExactly("THOUGHT", "TOOL_CALL", "ANSWER");
        Map<String, Object> toolStep = steps.get(1);
        assertThat(toolStep.get("ok")).isEqualTo(false);
        assertThat(String.valueOf(toolStep.get("result"))).contains("未注册的工具");

        ResponseEntity<Map> history = rest.exchange("/api/v1/studio/apps/" + appId + "/agent/runs",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> runs = (List<Map<String, Object>>) history.getBody().get("data");
        assertThat(runs).hasSize(1);
        assertThat(runs.get(0).get("status")).isEqualTo("SUCCESS");
        assertThat(((Number) runs.get(0).get("stepCount")).intValue()).isEqualTo(3);

        ResponseEntity<Map> detail = rest.exchange("/api/v1/studio/runs/" + runId,
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        Map<String, Object> detailData = (Map<String, Object>) detail.getBody().get("data");
        assertThat((List<Map<String, Object>>) detailData.get("steps")).hasSize(3);

        String otherToken = register();
        ResponseEntity<Map> crossTenant = rest.exchange("/api/v1/studio/runs/" + runId,
                HttpMethod.GET, new HttpEntity<>(headers(otherToken)), Map.class);
        assertThat(crossTenant.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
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
                "email", "agent-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "轨迹工作空间"), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) response.getBody().get("data");
        return String.valueOf(data.get("token"));
    }

    private static HttpHeaders headers(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }
}
