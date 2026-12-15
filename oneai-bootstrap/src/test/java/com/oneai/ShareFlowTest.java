package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

/**
 * 应用发布与分享：免登录对话、密码校验、停用、跨租户隔离与对话日志反馈。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ShareFlowTest {

    private static final Pattern LOG_ID = Pattern.compile("\"logId\"\\s*:\\s*\"([^\"]+)\"");

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @SuppressWarnings("unchecked")
    void 分享链接可免登录对话并写入日志() {
        String token = register();
        String appId = createAgentApp(token);

        Map<String, Object> share = post(token, "/api/v1/studio/apps/" + appId + "/shares",
                Map.of("name", "官网客服"));
        String shareToken = String.valueOf(share.get("token"));
        assertThat(share.get("enabled")).isEqualTo(true);
        assertThat(share.get("requirePassword")).isEqualTo(false);

        ResponseEntity<Map> info = rest.getForEntity("/api/v1/public/shares/" + shareToken, Map.class);
        assertThat(info.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> infoData = (Map<String, Object>) info.getBody().get("data");
        assertThat(infoData.get("appName")).isEqualTo("分享客服");

        HttpHeaders publicHeaders = new HttpHeaders();
        publicHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> stream = rest.exchange("/api/v1/public/shares/" + shareToken + "/chat",
                HttpMethod.POST, new HttpEntity<>(Map.of("message", "退款多久到账", "history", List.of()),
                        publicHeaders), String.class);
        assertThat(stream.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stream.getBody()).contains("event:citations").contains("event:delta").contains("event:done");

        ResponseEntity<Map> shares = rest.exchange("/api/v1/studio/apps/" + appId + "/shares",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> shareList = (List<Map<String, Object>>) shares.getBody().get("data");
        assertThat(((Number) shareList.get(0).get("accessCount")).longValue()).isGreaterThanOrEqualTo(1);

        ResponseEntity<Map> logs = rest.exchange("/api/v1/chat/logs?appId=" + appId, HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> logList = (List<Map<String, Object>>) logs.getBody().get("data");
        assertThat(logList).hasSize(1);
        assertThat(logList.get(0).get("source")).isEqualTo("SHARE");
        assertThat(String.valueOf(logList.get(0).get("question"))).isEqualTo("退款多久到账");

        Matcher matcher = LOG_ID.matcher(stream.getBody());
        assertThat(matcher.find()).isTrue();
        String logId = matcher.group(1);

        HttpHeaders feedbackHeaders = new HttpHeaders();
        feedbackHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> fed = rest.exchange(
                "/api/v1/public/shares/" + shareToken + "/logs/" + logId + "/feedback",
                HttpMethod.POST, new HttpEntity<>(Map.of("value", 1, "note", "分享页点赞"), feedbackHeaders),
                Map.class);
        assertThat(fed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<String, Object>) fed.getBody().get("data")).get("feedback")).isEqualTo(1);

        ResponseEntity<Map> stats = rest.exchange("/api/v1/chat/logs/stats?appId=" + appId, HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        Map<String, Object> statsData = (Map<String, Object>) stats.getBody().get("data");
        assertThat(((Number) statsData.get("up")).longValue()).isEqualTo(1);
        assertThat(((Number) statsData.get("total")).longValue()).isEqualTo(1);
    }

    @Test
    void 分享密码错误返回401且停用后返回404() throws Exception {
        String token = register();
        String appId = createAgentApp(token);
        Map<String, Object> share = post(token, "/api/v1/studio/apps/" + appId + "/shares",
                Map.of("name", "付费客户", "password", "s3cret"));
        String shareToken = String.valueOf(share.get("token"));
        String shareId = String.valueOf(share.get("id"));
        assertThat(share.get("requirePassword")).isEqualTo(true);

        HttpHeaders publicHeaders = new HttpHeaders();
        publicHeaders.setContentType(MediaType.APPLICATION_JSON);
        // 401 走 MockMvc 断言：TestRestTemplate 的 HttpURLConnection 在流式 POST 收到 401 时无法读取响应
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/public/shares/{token}/verify", shareToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized());

        publicHeaders.set("X-Share-Password", "s3cret");
        ResponseEntity<Map> verified = rest.exchange("/api/v1/public/shares/" + shareToken + "/verify",
                HttpMethod.POST, new HttpEntity<>(null, publicHeaders), Map.class);
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> allowed = rest.exchange("/api/v1/public/shares/" + shareToken + "/chat",
                HttpMethod.POST, new HttpEntity<>(Map.of("message", "你好", "history", List.of()),
                        publicHeaders), String.class);
        assertThat(allowed.getStatusCode()).isEqualTo(HttpStatus.OK);

        rest.exchange("/api/v1/studio/apps/" + appId + "/shares/" + shareId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("enabled", false), headers(token)), Map.class);
        ResponseEntity<Map> disabled = rest.getForEntity("/api/v1/public/shares/" + shareToken, Map.class);
        assertThat(disabled.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void 跨租户无法管理他人分享() {
        String owner = register();
        String appId = createAgentApp(owner);
        post(owner, "/api/v1/studio/apps/" + appId + "/shares", Map.of("name", "内部链接"));

        String stranger = register();
        ResponseEntity<Map> list = rest.exchange("/api/v1/studio/apps/" + appId + "/shares",
                HttpMethod.GET, new HttpEntity<>(headers(stranger)), Map.class);
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @SuppressWarnings("unchecked")
    private String createAgentApp(String token) {
        Map<String, Object> app = post(token, "/api/v1/studio/apps", Map.of(
                "name", "分享客服", "type", "AGENT",
                "config", Map.of("systemPrompt", "你是客服助手", "knowledgeBaseIds", List.of())));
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
                "email", "share-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "分享工作空间"), Map.class);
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
