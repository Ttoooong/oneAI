package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * Agent 交互增强：应用级变量渲染、对话内文件上传与 AUTO 工具模式。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AgentInteractionFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 变量渲染与文件上传可随对话发送() {
        String token = register();
        String fileId = upload(token, "refund.txt", "退款 3 个工作日内到账。");

        Map<String, Object> app = post(token, "/api/v1/studio/apps", Map.of(
                "name", "变量助手", "type", "AGENT",
                "config", Map.of(
                        "systemPrompt", "你是{{persona}}。",
                        "variables", Map.of("persona", "默认客服"),
                        "toolMode", "AUTO")));
        String appId = String.valueOf(app.get("id"));

        HttpHeaders streamHeaders = headers(token);
        streamHeaders.setAccept(List.of(MediaType.TEXT_EVENT_STREAM));
        ResponseEntity<String> stream = rest.exchange("/api/v1/studio/apps/" + appId + "/completions",
                HttpMethod.POST, new HttpEntity<>(Map.of(
                        "message", "你好，我是{{persona}}",
                        "history", List.of(),
                        "variables", Map.of("persona", "张三"),
                        "fileIds", List.of(fileId)), streamHeaders), String.class);
        assertThat(stream.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stream.getBody()).contains("event:delta").contains("张三");

        ResponseEntity<Map> logs = rest.exchange("/api/v1/chat/logs?appId=" + appId, HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> logList = (List<Map<String, Object>>) logs.getBody().get("data");
        assertThat(logList).hasSize(1);
        assertThat(String.valueOf(logList.get(0).get("question"))).isEqualTo("你好，我是张三");
    }

    @SuppressWarnings("unchecked")
    private String upload(String token, String filename, String content) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return filename;
            }
        });
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        ResponseEntity<Map> response = rest.exchange("/api/v1/files", HttpMethod.POST,
                new HttpEntity<>(form, headers), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return String.valueOf(((Map<String, Object>) response.getBody().get("data")).get("fileId"));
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
                "email", "agent-interaction-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "Agent 交互空间"), Map.class);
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
