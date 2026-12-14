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
 * 编排平台端到端：应用、工作流运行、Agent 流式对话、MCP、技能、概览。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class StudioFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @LocalServerPort
    private int port;

    @Test
    @SuppressWarnings("unchecked")
    void 工作流应用创建后可直接运行() {
        String token = register();
        Map<String, Object> app = createApp(token, "客服分流", "WORKFLOW");
        String appId = String.valueOf(app.get("id"));
        assertThat(app.get("type")).isEqualTo("WORKFLOW");

        ResponseEntity<Map> run = rest.exchange("/api/v1/studio/apps/" + appId + "/workflow/run",
                HttpMethod.POST, new HttpEntity<>(Map.of("input", "我要申请退款"), headers(token)), Map.class);
        assertThat(run.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) run.getBody().get("data");
        assertThat(data.get("status")).isEqualTo("SUCCESS");
        assertThat(String.valueOf(data.get("output"))).isNotBlank();
        List<Map<String, Object>> steps = (List<Map<String, Object>>) data.get("steps");
        assertThat(steps).hasSizeGreaterThanOrEqualTo(3);

        ResponseEntity<Map> history = rest.exchange("/api/v1/studio/apps/" + appId + "/runs",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> runs = (List<Map<String, Object>>) history.getBody().get("data");
        assertThat(runs).hasSize(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void Agent对话返回引用与流式增量() {
        String token = register();
        String kbId = createKnowledgeBase(token);
        ingest(token, kbId);

        Map<String, Object> app = createApp(token, "售后 Agent",
                Map.of("type", "AGENT", "name", "售后 Agent",
                        "config", Map.of("systemPrompt", "你是售后助手", "knowledgeBaseIds", List.of(kbId))));
        String appId = String.valueOf(app.get("id"));

        HttpHeaders httpHeaders = headers(token);
        httpHeaders.setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> body = Map.of("message", "退款需要几天到账", "history", List.of());
        ResponseEntity<String> stream = rest.exchange("/api/v1/studio/apps/" + appId + "/completions",
                HttpMethod.POST, new HttpEntity<>(body, httpHeaders), String.class);

        assertThat(stream.getStatusCode()).isEqualTo(HttpStatus.OK);
        String text = stream.getBody();
        assertThat(text).contains("event:citations").contains("event:delta").contains("event:done");
    }

    @Test
    @SuppressWarnings("unchecked")
    void MCP服务器可注册发现工具并调用() {
        String token = register();
        Map<String, Object> server = registerMcpServer(token);
        String serverId = String.valueOf(server.get("id"));
        assertThat(server.get("status")).isEqualTo("CONNECTED");
        List<Map<String, Object>> tools = (List<Map<String, Object>>) server.get("tools");
        assertThat(tools).hasSizeGreaterThanOrEqualTo(5);

        ResponseEntity<Map> call = rest.exchange("/api/v1/studio/mcp/servers/" + serverId + "/tools/call",
                HttpMethod.POST, new HttpEntity<>(Map.of("toolName", "calculator",
                        "arguments", Map.of("expression", "(12+8)*3")), headers(token)), Map.class);
        Map<String, Object> data = (Map<String, Object>) call.getBody().get("data");
        assertThat(String.valueOf(data.get("content"))).contains("60");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 技能列表含内置技能且可试运行() {
        String token = register();
        ResponseEntity<Map> list = rest.exchange("/api/v1/studio/skills", HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> skills = (List<Map<String, Object>>) list.getBody().get("data");
        assertThat(skills).hasSizeGreaterThanOrEqualTo(3);
        assertThat(skills).anyMatch(skill -> Boolean.TRUE.equals(skill.get("builtin")));

        String skillId = String.valueOf(skills.get(0).get("id"));
        ResponseEntity<Map> run = rest.exchange("/api/v1/studio/skills/" + skillId + "/run",
                HttpMethod.POST, new HttpEntity<>(Map.of("input", "oneAI 是一个知识库问答平台"),
                        headers(token)), Map.class);
        Map<String, Object> data = (Map<String, Object>) run.getBody().get("data");
        assertThat(String.valueOf(data.get("output"))).isNotBlank();
    }

    @Test
    @SuppressWarnings("unchecked")
    void 概览统计反映各平台资源规模() {
        String token = register();
        createApp(token, "概览工作流", "WORKFLOW");
        rest.exchange("/api/v1/studio/skills", HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);

        ResponseEntity<Map> overview = rest.exchange("/api/v1/studio/overview", HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        Map<String, Object> data = (Map<String, Object>) overview.getBody().get("data");
        assertThat(((Number) data.get("apps")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(((Number) data.get("workflows")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(((Number) data.get("skills")).intValue()).isGreaterThanOrEqualTo(3);
        assertThat(data.get("recentApps")).isNotNull();
    }

    private Map<String, Object> registerMcpServer(String token) {
        return post(token, "/api/v1/studio/mcp/servers", Map.of(
                "name", "内置工具集",
                "endpoint", "http://localhost:" + port + "/mcp",
                "transport", "HTTP"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> createApp(String token, String name, String type) {
        return createApp(token, name, Map.of("name", name, "type", type));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> createApp(String token, String name, Map<String, Object> body) {
        ResponseEntity<Map> created = rest.exchange("/api/v1/studio/apps", HttpMethod.POST,
                new HttpEntity<>(body, headers(token)), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (Map<String, Object>) created.getBody().get("data");
    }

    @SuppressWarnings("unchecked")
    private String createKnowledgeBase(String token) {
        Map<String, Object> kb = post(token, "/api/v1/knowledge-bases",
                Map.of("name", "售后知识库", "description", "退款与售后政策"));
        return String.valueOf(kb.get("id"));
    }

    private void ingest(String token, String kbId) {
        post(token, "/api/v1/knowledge-bases/" + kbId + "/documents/text", Map.of(
                "name", "退款政策",
                "content", "退款申请提交后 1 个工作日内审核，审核通过后 3 到 5 个工作日原路退回。"));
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
                "email", "studio-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "编排工作空间"), Map.class);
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
