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
 * 工作流触发器：Webhook、定时任务、断点重跑与子流程节点。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WorkflowTriggerFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void Webhook与定时触发及断点重跑和子流程() {
        String token = register();
        String appId = createWorkflow(token, "被调用的子流程", null);

        Map<String, Object> webhook = post(token, "/api/v1/studio/apps/" + appId + "/triggers",
                Map.of("type", "WEBHOOK", "name", "外部回调", "input", "来自 Webhook"));
        String hookToken = String.valueOf(webhook.get("token"));
        assertThat(hookToken).isNotBlank();

        // 公开 Webhook 不需要登录态
        HttpHeaders publicHeaders = new HttpHeaders();
        publicHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> hook = rest.exchange("/api/v1/public/hooks/" + hookToken, HttpMethod.POST,
                new HttpEntity<>(Map.of("input", "外部输入"), publicHeaders), Map.class);
        assertThat(hook.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> hookRun = (Map<String, Object>) hook.getBody().get("data");
        assertThat(hookRun.get("status")).isEqualTo("SUCCESS");

        Map<String, Object> schedule = post(token, "/api/v1/studio/apps/" + appId + "/triggers",
                Map.of("type", "SCHEDULE", "name", "每十分钟", "intervalMinutes", 10));
        ResponseEntity<Map> scheduled = rest.exchange(
                "/api/v1/studio/apps/" + appId + "/triggers/" + schedule.get("id") + "/run",
                HttpMethod.POST, new HttpEntity<>(Map.of("input", "定时输入"), headers(token)), Map.class);
        assertThat(scheduled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<String, Object>) scheduled.getBody().get("data")).get("status")).isEqualTo("SUCCESS");

        ResponseEntity<Map> triggers = rest.exchange("/api/v1/studio/apps/" + appId + "/triggers",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> triggerList = (List<Map<String, Object>>) triggers.getBody().get("data");
        assertThat(triggerList).hasSize(2);
        assertThat(triggerList).allSatisfy(item -> {
            assertThat(item.get("lastRunAt")).isNotNull();
            assertThat(item.get("lastStatus")).isEqualTo("SUCCESS");
        });

        // 断点重跑：用历史输入生成新的运行记录
        ResponseEntity<Map> runs = rest.exchange("/api/v1/studio/apps/" + appId + "/runs", HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> runList = (List<Map<String, Object>>) runs.getBody().get("data");
        assertThat(runList).isNotEmpty();
        String runId = String.valueOf(runList.get(0).get("id"));
        ResponseEntity<Map> replay = rest.exchange(
                "/api/v1/studio/apps/" + appId + "/runs/" + runId + "/replay",
                HttpMethod.POST, new HttpEntity<>(null, headers(token)), Map.class);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> replayRun = (Map<String, Object>) replay.getBody().get("data");
        assertThat(replayRun.get("id")).isNotEqualTo(runId);
        assertThat(replayRun.get("status")).isEqualTo("SUCCESS");

        // 子流程：B 调用 A，输出应透传 A 的结果
        String parentId = createWorkflow(token, "父流程", appId);
        ResponseEntity<Map> parentRun = rest.exchange(
                "/api/v1/studio/apps/" + parentId + "/workflow/run",
                HttpMethod.POST, new HttpEntity<>(Map.of("input", "父流程输入"), headers(token)), Map.class);
        assertThat(parentRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> parentResult = (Map<String, Object>) parentRun.getBody().get("data");
        assertThat(parentResult.get("status")).isEqualTo("SUCCESS");
        assertThat(String.valueOf(parentResult.get("output"))).isNotBlank();
    }

    @SuppressWarnings("unchecked")
    private String createWorkflow(String token, String name, String subflowAppId) {
        Map<String, Object> graph;
        if (subflowAppId == null) {
            graph = Map.of(
                    "nodes", List.of(
                            Map.of("id", "start", "type", "START", "name", "开始", "x", 0, "y", 0,
                                    "config", Map.of()),
                            Map.of("id", "llm-1", "type", "LLM", "name", "回答", "x", 200, "y", 0,
                                    "config", Map.of("prompt", "{{input}}"))),
                    "edges", List.of(Map.of("id", "e1", "source", "start", "target", "llm-1")));
        } else {
            graph = Map.of(
                    "nodes", List.of(
                            Map.of("id", "start", "type", "START", "name", "开始", "x", 0, "y", 0,
                                    "config", Map.of()),
                            Map.of("id", "sub-1", "type", "SUBFLOW", "name", "子流程", "x", 200, "y", 0,
                                    "config", Map.of("appId", subflowAppId, "input", "{{input}}")),
                            Map.of("id", "answer-1", "type", "ANSWER", "name", "输出", "x", 400, "y", 0,
                                    "config", Map.of("template", "{{sub-1.text}}"))),
                    "edges", List.of(
                            Map.of("id", "e1", "source", "start", "target", "sub-1"),
                            Map.of("id", "e2", "source", "sub-1", "target", "answer-1")));
        }
        Map<String, Object> app = post(token, "/api/v1/studio/apps", Map.of(
                "name", name, "type", "WORKFLOW", "config", Map.of("graph", graph)));
        return String.valueOf(app.get("id"));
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
                "email", "trigger-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "触发器工作空间"), Map.class);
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
