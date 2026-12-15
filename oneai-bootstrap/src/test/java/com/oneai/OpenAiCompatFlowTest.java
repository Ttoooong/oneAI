package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import java.util.Map;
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
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * OpenAI 兼容端点：模型列表、非流式与流式补全，使用 API Key 鉴权。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenAiCompatFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @SuppressWarnings("unchecked")
    void OpenAI兼容接口支持流式与非流式() throws Exception {
        String token = register();
        ResponseEntity<Map> created = rest.exchange("/api/v1/api-keys", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "openai-sdk", "scopes", List.of("chat")), jsonHeaders(token)),
                Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        String apiKey = String.valueOf(((Map<String, Object>) created.getBody().get("data")).get("plainKey"));
        assertThat(apiKey).startsWith("oai_");

        HttpHeaders auth = new HttpHeaders();
        auth.setBearerAuth(apiKey);
        auth.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<Map> models = rest.exchange("/v1/models", HttpMethod.GET,
                new HttpEntity<>(auth), Map.class);
        assertThat(models.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(models.getBody().get("object")).isEqualTo("list");
        assertThat((List<Map<String, Object>>) models.getBody().get("data")).isNotEmpty();

        String nonStreamBody = objectMapper.writeValueAsString(Map.of(
                "model", "test-model",
                "messages", List.of(Map.of("role", "user", "content", "你好")),
                "stream", false));
        var mvcResult = mockMvc.perform(post("/v1/chat/completions")
                .header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(nonStreamBody)).andReturn();
        int status = mvcResult.getResponse().getStatus();
        String body = mvcResult.getResponse().getContentAsString();
        assertThat(status).withFailMessage("status=%s body=%s", status, body).isEqualTo(200);
        Map<String, Object> completion = objectMapper.readValue(body, Map.class);
        assertThat(completion.get("object")).isEqualTo("chat.completion");
        List<Map<String, Object>> choices = (List<Map<String, Object>>) completion.get("choices");
        assertThat(((Map<String, Object>) choices.get(0).get("message")).get("content")).asString().isNotBlank();
        assertThat(((Map<String, Object>) completion.get("usage")).get("total_tokens")).isNotNull();

        HttpHeaders streamHeaders = new HttpHeaders();
        streamHeaders.setBearerAuth(apiKey);
        streamHeaders.setContentType(MediaType.APPLICATION_JSON);
        streamHeaders.setAccept(List.of(MediaType.TEXT_EVENT_STREAM));
        ResponseEntity<String> stream = rest.exchange("/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "messages", List.of(Map.of("role", "user", "content", "流式测试")),
                        "stream", true), streamHeaders), String.class);
        assertThat(stream.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stream.getBody()).contains("data:").contains("chat.completion.chunk").contains("[DONE]");
    }

    @SuppressWarnings("unchecked")
    private String register() {
        ResponseEntity<Map> response = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", "openai-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "OpenAI 兼容空间"), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return String.valueOf(((Map<String, Object>) response.getBody().get("data")).get("token"));
    }

    private static HttpHeaders jsonHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }
}
