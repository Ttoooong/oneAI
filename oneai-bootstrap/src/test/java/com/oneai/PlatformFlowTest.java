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
 * 平台能力端到端：控制台对话与反馈、邀请与工作空间切换、目录树、标注回流、
 * 触发器、插件、配额、OpenAI 兼容端点与指标。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PlatformFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @LocalServerPort
    private int port;

    @Test
    @SuppressWarnings("unchecked")
    void 控制台对话写入日志并可反馈() {
        String token = register("chat");
        Map<String, Object> app = post(token, "/api/v1/studio/apps", Map.of(
                "name", "控制台对话", "type", "CHAT",
                "config", Map.of("systemPrompt", "你是{{role}}", "variables",
                        List.of(Map.of("name", "role", "defaultValue", "客服助手")))));
        String appId = String.valueOf(app.get("id"));

        HttpHeaders headers = headers(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> stream = rest.exchange("/api/v1/studio/apps/" + appId + "/completions",
                HttpMethod.POST, new HttpEntity<>(Map.of(
                        "message", "你好，介绍一下你自己",
                        "variables", Map.of("role", "退款专家"),
                        "fileIds", List.of()), headers), String.class);
        assertThat(stream.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stream.getBody()).contains("event:done").contains("logId");

        ResponseEntity<Map> logs = rest.exchange("/api/v1/studio/apps/" + appId + "/logs",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> data = (List<Map<String, Object>>) logs.getBody().get("data");
        assertThat(data).hasSize(1);
        String logId = String.valueOf(data.get(0).get("id"));
        assertThat(String.valueOf(data.get(0).get("question"))).contains("介绍一下");

        Map<String, Object> feedback = post(token, "/api/v1/studio/logs/" + logId + "/feedback",
                Map.of("feedback", "GOOD", "comment", "回答准确"));
        assertThat(feedback.get("feedback")).isEqualTo("GOOD");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 邀请链接支持已注册用户与注册新用户加入() {
        String ownerToken = register("invite-owner");
        Map<String, Object> invite = post(ownerToken, "/api/v1/tenant/invites",
                Map.of("role", "MEMBER", "expireDays", 3));
        String token = String.valueOf(invite.get("token"));

        ResponseEntity<Map> preview = rest.getForEntity("/api/v1/auth/invites/" + token, Map.class);
        assertThat(preview.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<String, Object>) preview.getBody().get("data")).get("role")).isEqualTo("MEMBER");

        // 已注册用户接受邀请后会拿到邀请方租户的新 token
        String memberToken = register("invite-member");
        ResponseEntity<Map> accepted = rest.exchange("/api/v1/tenant/invites/" + token + "/accept",
                HttpMethod.POST, new HttpEntity<>(headers(memberToken)), Map.class);
        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.OK);
        String switched = String.valueOf(((Map<String, Object>) accepted.getBody().get("data")).get("token"));

        ResponseEntity<Map> workspaces = rest.exchange("/api/v1/tenant/workspaces", HttpMethod.GET,
                new HttpEntity<>(headers(switched)), Map.class);
        assertThat((List<Object>) workspaces.getBody().get("data")).hasSize(2);

        // 未注册用户携带邀请 token 注册，直接加入邀请方工作空间
        Map<String, Object> invite2 = post(ownerToken, "/api/v1/tenant/invites", Map.of("role", "ADMIN"));
        ResponseEntity<Map> registered = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", "invited-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "inviteToken", String.valueOf(invite2.get("token"))), Map.class);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> tenant = (Map<String, Object>) ((Map<String, Object>) registered.getBody().get("data"))
                .get("tenant");
        assertThat(String.valueOf(tenant.get("name"))).contains("工作空间");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 目录树移动与标注纠错回流() {
        String token = register("kb");
        Map<String, Object> folder = post(token, "/api/v1/knowledge-bases",
                Map.of("name", "售后目录", "type", "FOLDER"));
        Map<String, Object> dataset = post(token, "/api/v1/knowledge-bases",
                Map.of("name", "退款知识库", "type", "DATASET"));
        String folderId = String.valueOf(folder.get("id"));
        String kbId = String.valueOf(dataset.get("id"));

        ResponseEntity<Map> moved = rest.exchange("/api/v1/knowledge-bases/" + kbId + "/move",
                HttpMethod.POST, new HttpEntity<>(Map.of("parentId", folderId), headers(token)), Map.class);
        assertThat(moved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<String, Object>) moved.getBody().get("data")).get("parentId")).isEqualTo(folderId);

        Map<String, Object> document = post(token, "/api/v1/knowledge-bases/" + kbId + "/documents/text",
                Map.of("name", "退款时效", "content", "审核通过后 3 到 5 个工作日退款。"));
        String documentId = String.valueOf(document.get("id"));
        ResponseEntity<Map> chunks = rest.exchange(
                "/api/v1/knowledge-bases/" + kbId + "/documents/" + documentId + "/chunks",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> chunkList = (List<Map<String, Object>>) chunks.getBody().get("data");
        assertThat(chunkList).isNotEmpty();
        String chunkId = String.valueOf(chunkList.get(0).get("id"));

        Map<String, Object> annotation = post(token, "/api/v1/knowledge-bases/" + kbId + "/annotations",
                Map.of("chunkId", chunkId, "question", "退款多久到账",
                        "correctedAnswer", "审核通过后 1 到 3 个工作日退款。"));
        assertThat(annotation.get("status")).isEqualTo("PENDING");

        Map<String, Object> applied = post(token,
                "/api/v1/knowledge-bases/" + kbId + "/annotations/" + annotation.get("id") + "/apply", Map.of());
        assertThat(applied.get("status")).isEqualTo("APPLIED");

        ResponseEntity<Map> after = rest.exchange(
                "/api/v1/knowledge-bases/" + kbId + "/documents/" + documentId + "/chunks",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> updated = (List<Map<String, Object>>) after.getBody().get("data");
        assertThat(String.valueOf(updated.get(0).get("content"))).contains("1 到 3 个工作日");
    }

    @Test
    @SuppressWarnings("unchecked")
    void Webhook触发器无需登录即可运行工作流() {
        String token = register("trigger");
        Map<String, Object> app = post(token, "/api/v1/studio/apps",
                Map.of("name", "定时报表", "type", "WORKFLOW"));
        String appId = String.valueOf(app.get("id"));

        Map<String, Object> trigger = post(token, "/api/v1/studio/apps/" + appId + "/triggers",
                Map.of("type", "WEBHOOK", "input", "默认输入"));
        assertThat(String.valueOf(trigger.get("hookPath"))).startsWith("/api/v1/public/hooks/");
        String hook = String.valueOf(trigger.get("hookPath"));

        HttpHeaders plain = new HttpHeaders();
        plain.setContentType(MediaType.TEXT_PLAIN);
        ResponseEntity<Map> run = rest.exchange(hook, HttpMethod.POST,
                new HttpEntity<>("来自 Webhook 的输入", plain), Map.class);
        assertThat(run.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) run.getBody().get("data");
        assertThat(data.get("status")).isEqualTo("SUCCESS");
        assertThat(String.valueOf(data.get("input"))).contains("Webhook");

        ResponseEntity<Map> invalid = rest.exchange("/api/v1/studio/apps/" + appId + "/triggers",
                HttpMethod.POST, new HttpEntity<>(Map.of("type", "CRON", "cron", "bad-cron"), headers(token)),
                Map.class);
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        // 重跑历史运行：输出保持成功
        String runId = String.valueOf(data.get("id"));
        ResponseEntity<Map> replay = rest.exchange("/api/v1/studio/apps/" + appId + "/runs/" + runId + "/replay",
                HttpMethod.POST, new HttpEntity<>(Map.of(), headers(token)), Map.class);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<String, Object>) replay.getBody().get("data")).get("status")).isEqualTo("SUCCESS");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 插件可创建导入并调用本地接口() {
        String token = register("plugin");
        String base = "http://localhost:" + port;
        Map<String, Object> plugin = post(token, "/api/v1/studio/plugins", Map.of(
                "name", "健康检查", "description", "读取本地健康状态",
                "method", "GET", "url", base + "/actuator/health", "headers", Map.of(), "params", List.of()));
        assertThat(plugin.get("method")).isEqualTo("GET");
        String pluginId = String.valueOf(plugin.get("id"));

        ResponseEntity<Map> invoked = rest.exchange("/api/v1/studio/plugins/" + pluginId + "/invoke",
                HttpMethod.POST, new HttpEntity<>(Map.of("arguments", Map.of()), headers(token)), Map.class);
        assertThat(invoked.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> result = (Map<String, Object>) invoked.getBody().get("data");
        assertThat(((Number) result.get("status")).intValue()).isEqualTo(200);
        assertThat(String.valueOf(result.get("output"))).contains("UP");

        String spec = """
                openapi: 3.0.0
                info:
                  title: demo
                  version: 1.0.0
                servers:
                  - url: %s
                paths:
                  /actuator/health:
                    get:
                      operationId: healthCheck
                      summary: 健康检查
                """.formatted(base);
        Map<String, Object> imported = post(token, "/api/v1/studio/plugins/import", Map.of("spec", spec));
        assertThat(((Number) imported.get("imported")).intValue()).isEqualTo(1);

        ResponseEntity<Map> list = rest.exchange("/api/v1/studio/plugins", HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        assertThat((List<Object>) list.getBody().get("data")).hasSize(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 配额可查看可调整且成员无权限修改() {
        String ownerToken = register("quota-owner");
        ResponseEntity<Map> quota = rest.exchange("/api/v1/tenant/quota", HttpMethod.GET,
                new HttpEntity<>(headers(ownerToken)), Map.class);
        Map<String, Object> data = (Map<String, Object>) quota.getBody().get("data");
        assertThat(((Number) data.get("monthlyTokens")).intValue()).isGreaterThan(0);

        ResponseEntity<Map> updated = rest.exchange("/api/v1/tenant/quota", HttpMethod.PUT,
                new HttpEntity<>(Map.of("monthlyTokens", 123456, "rpm", 30), headers(ownerToken)), Map.class);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) ((Map<String, Object>) updated.getBody().get("data")).get("monthlyTokens")).intValue())
                .isEqualTo(123456);

        Map<String, Object> invite = post(ownerToken, "/api/v1/tenant/invites", Map.of("role", "MEMBER"));
        String memberToken = register("quota-member");
        ResponseEntity<Map> accepted = rest.exchange("/api/v1/tenant/invites/" + invite.get("token") + "/accept",
                HttpMethod.POST, new HttpEntity<>(headers(memberToken)), Map.class);
        String switched = String.valueOf(((Map<String, Object>) accepted.getBody().get("data")).get("token"));

        ResponseEntity<Map> forbidden = rest.exchange("/api/v1/tenant/quota", HttpMethod.PUT,
                new HttpEntity<>(Map.of("monthlyTokens", 1), headers(switched)), Map.class);
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @SuppressWarnings("unchecked")
    void OpenAI兼容端点可用APIKey调用() {
        String token = register("openai");
        Map<String, Object> created = post(token, "/api/v1/api-keys", Map.of("name", "sdk"));
        String plainKey = String.valueOf(created.get("plainKey"));

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(plainKey);
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<Map> models = rest.exchange("/v1/models", HttpMethod.GET,
                new HttpEntity<>(headers), Map.class);
        assertThat(models.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(models.getBody().get("object")).isEqualTo("list");

        ResponseEntity<Map> completion = rest.exchange("/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of("model", "oneai-chat", "messages",
                        List.of(Map.of("role", "user", "content", "你好"))), headers), Map.class);
        assertThat(completion.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> choices = (List<Map<String, Object>>) completion.getBody().get("choices");
        assertThat(choices).hasSize(1);
        assertThat(((Map<String, Object>) choices.get(0).get("message")).get("content")).isNotNull();
        assertThat(completion.getBody().get("usage")).isNotNull();

        ResponseEntity<Map> unauthorized = rest.getForEntity("/v1/models", Map.class);
        assertThat(unauthorized.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 指标面板返回租户维度数据() {
        String token = register("metrics");
        post(token, "/api/v1/studio/apps", Map.of("name", "指标应用", "type", "WORKFLOW"));
        ResponseEntity<Map> response = rest.exchange("/api/v1/metrics/overview", HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) response.getBody().get("data");
        assertThat(((Number) data.get("apps")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(data.get("daily")).isNotNull();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> post(String token, String path, Map<String, Object> body) {
        ResponseEntity<Map> response = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers(token)), Map.class);
        assertThat(response.getStatusCode()).as(path).isEqualTo(HttpStatus.OK);
        return (Map<String, Object>) response.getBody().get("data");
    }

    @SuppressWarnings("unchecked")
    private String register(String prefix) {
        String email = prefix + "-" + System.nanoTime() + "@example.com";
        ResponseEntity<Map> response = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "password123", "tenantName", prefix + " 工作空间"), Map.class);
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
