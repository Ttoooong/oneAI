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
 * CHAT 应用控制台对话：创建、列表过滤、流式回答与对话日志落库。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ChatAppFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 控制台可直接与CHAT应用对话并记录日志() {
        String token = register();

        Map<String, Object> app = post(token, "/api/v1/studio/apps", Map.of(
                "name", "控制台客服", "type", "CHAT",
                "config", Map.of("openingMessage", "你好，我是控制台客服")));
        String appId = String.valueOf(app.get("id"));
        assertThat(app.get("type")).isEqualTo("CHAT");

        ResponseEntity<Map> list = rest.exchange("/api/v1/studio/apps?type=CHAT", HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> apps = (List<Map<String, Object>>) list.getBody().get("data");
        assertThat(apps).extracting(item -> item.get("id")).contains(appId);

        HttpHeaders streamHeaders = headers(token);
        streamHeaders.setAccept(List.of(MediaType.TEXT_EVENT_STREAM));
        ResponseEntity<String> stream = rest.exchange("/api/v1/studio/apps/" + appId + "/completions",
                HttpMethod.POST, new HttpEntity<>(Map.of("message", "你好", "history", List.of()), streamHeaders),
                String.class);
        assertThat(stream.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stream.getBody()).contains("event:citations").contains("event:delta")
                .contains("event:done").contains("logId");

        ResponseEntity<Map> logs = rest.exchange("/api/v1/chat/logs?appId=" + appId, HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> logList = (List<Map<String, Object>>) logs.getBody().get("data");
        assertThat(logList).hasSize(1);
        assertThat(logList.get(0).get("source")).isEqualTo("CONSOLE");
        assertThat(String.valueOf(logList.get(0).get("question"))).isEqualTo("你好");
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
                "email", "chat-app-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "对话应用工作空间"), Map.class);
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
