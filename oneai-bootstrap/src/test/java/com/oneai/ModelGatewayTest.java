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
 * OpenAI 兼容模型网关：鉴权、非流式、流式帧、向量与模型列表。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ModelGatewayTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 非流式对话返回OpenAI结构并记录用量() {
        String key = createApiKey();

        ResponseEntity<Map> response = rest.exchange("/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "model", "gpt-4o-mini",
                        "messages", List.of(Map.of("role", "user", "content", "你好"))),
                        headers(key)), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> body = response.getBody();
        assertThat(body.get("object")).isEqualTo("chat.completion");
        List<Map<String, Object>> choices = (List<Map<String, Object>>) body.get("choices");
        Map<String, Object> message = (Map<String, Object>) choices.get(0).get("message");
        assertThat(String.valueOf(message.get("content"))).contains("模拟回答").contains("你好");
        Map<String, Object> usage = (Map<String, Object>) body.get("usage");
        assertThat(((Number) usage.get("total_tokens")).intValue()).isPositive();
        assertThat(body.get("model")).isEqualTo("fake-chat");
    }

    @Test
    void 流式对话输出OpenAI帧并以DONE结束() {
        String key = createApiKey();
        HttpHeaders headers = headers(key);
        headers.setAccept(List.of(MediaType.TEXT_EVENT_STREAM));

        ResponseEntity<String> response = rest.exchange("/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "model", "gpt-4o-mini",
                        "stream", true,
                        "messages", List.of(Map.of("role", "user", "content", "流式"))),
                        headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = response.getBody();
        assertThat(body).contains("data: ");
        assertThat(body).contains("\"object\":\"chat.completion.chunk\"");
        assertThat(body).contains("\"finish_reason\":\"stop\"");
        assertThat(body).endsWith("data: [DONE]\n\n");
    }

    @Test
    void 无效Key返回401与OpenAI错误结构() {
        ResponseEntity<Map> response = rest.exchange("/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "model", "x",
                        "messages", List.of(Map.of("role", "user", "content", "hi"))),
                        headers("oai_invalid")), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        Map<String, Object> error = (Map<String, Object>) response.getBody().get("error");
        assertThat(String.valueOf(error.get("message"))).contains("API Key");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 向量与模型列表端点可用() {
        String key = createApiKey();

        ResponseEntity<Map> embeddings = rest.exchange("/v1/embeddings", HttpMethod.POST,
                new HttpEntity<>(Map.of("model", "text-embedding-3-small", "input", List.of("a", "bbb")),
                        headers(key)), Map.class);
        assertThat(embeddings.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> data = (List<Map<String, Object>>) embeddings.getBody().get("data");
        assertThat(data).hasSize(2);
        assertThat((List<Float>) data.get(0).get("embedding")).isNotEmpty();

        ResponseEntity<Map> models = rest.exchange("/v1/models", HttpMethod.GET,
                new HttpEntity<>(headers(key)), Map.class);
        assertThat(models.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> modelList = (List<Map<String, Object>>) models.getBody().get("data");
        assertThat(modelList).hasSize(1);
        assertThat(modelList.get(0).get("id")).isEqualTo("fake-chat");
    }

    @SuppressWarnings("unchecked")
    private String createApiKey() {
        ResponseEntity<Map> register = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", "gateway-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "网关工作空间"), Map.class);
        Map<String, Object> auth = (Map<String, Object>) register.getBody().get("data");
        String token = String.valueOf(auth.get("token"));

        ResponseEntity<Map> created = rest.exchange("/api/v1/api-keys", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "sdk"), headers(token)), Map.class);
        Map<String, Object> keyView = (Map<String, Object>) created.getBody().get("data");
        return String.valueOf(keyView.get("plainKey"));
    }

    private static HttpHeaders headers(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }
}
