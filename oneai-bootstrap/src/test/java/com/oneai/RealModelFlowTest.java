package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.TestPropertySource;

/**
 * 端到端验证真实模型链路：入库 → 向量化 → 混合检索 → 流式对话。
 *
 * <p>需要真实凭据与出网条件，未配置时跳过，不影响默认测试流程。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "oneai.ai.provider=anthropic",
        "oneai.ai.anthropic.base-url=https://api.minimax.cn/anthropic",
        "oneai.ai.anthropic.embedding-base-url=https://api.minimax.cn/v1",
        "oneai.ai.anthropic.chat-model=minimax-M3",
        "oneai.ai.anthropic.embedding-model=embo-01",
        "oneai.ai.anthropic.embedding-dim=1536",
        "oneai.vector.store=memory"
})
class RealModelFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @BeforeEach
    void requireCredentials() {
        assumeTrue(System.getenv("ONEAI_ANTHROPIC_API_KEY") != null
                        && !System.getenv("ONEAI_ANTHROPIC_API_KEY").isBlank(),
                "未配置 ONEAI_ANTHROPIC_API_KEY，跳过真实模型测试");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 真实模型跑通入库检索与对话() {
        String token = register();

        Map<String, Object> kb = post(token, "/api/v1/knowledge-bases",
                Map.of("name", "真实模型知识库", "description", "端到端验证"));
        String kbId = String.valueOf(kb.get("id"));

        post(token, "/api/v1/knowledge-bases/" + kbId + "/documents/text", Map.of(
                "name", "退款政策",
                "content", "退款申请提交后 1 个工作日内审核，审核通过后 3 到 5 个工作日原路退回。"));

        ResponseEntity<Map> search = rest.exchange("/api/v1/knowledge-bases/" + kbId + "/search",
                HttpMethod.POST, new HttpEntity<>(Map.of("query", "退款多久到账", "topK", 3),
                        headers(token)), Map.class);
        assertThat(search.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> searchData = (Map<String, Object>) search.getBody().get("data");
        List<Map<String, Object>> hits = (List<Map<String, Object>>) searchData.get("hits");
        assertThat(hits).isNotEmpty();
        System.out.println("[search] mode=" + searchData.get("mode")
                + " hits=" + hits.size() + " top=" + hits.get(0).get("content"));

        Map<String, Object> session = post(token, "/api/v1/chat/sessions", Map.of("title", "真实模型会话"));
        String sessionId = String.valueOf(session.get("id"));

        HttpHeaders httpHeaders = headers(token);
        httpHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> stream = rest.exchange("/api/v1/chat/completions",
                HttpMethod.POST, new HttpEntity<>(Map.of(
                        "sessionId", sessionId,
                        "message", "退款需要多久到账？请依据资料回答。",
                        "knowledgeBaseIds", List.of(kbId)), httpHeaders), String.class);
        assertThat(stream.getStatusCode()).isEqualTo(HttpStatus.OK);
        String text = stream.getBody();
        assertThat(text).contains("event:citations").contains("event:delta").contains("event:done");
        System.out.println("[chat] stream length=" + text.length());
        System.out.println("[chat] raw stream:\n" + text);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> post(String token, String path, Map<String, Object> body) {
        ResponseEntity<Map> response = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers(token)), Map.class);
        assertThat(response.getStatusCode()).as(path).isEqualTo(HttpStatus.OK);
        return (Map<String, Object>) response.getBody().get("data");
    }

    @SuppressWarnings("unchecked")
    private String register() {
        ResponseEntity<Map> response = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", "real-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "真实模型工作空间"), Map.class);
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
