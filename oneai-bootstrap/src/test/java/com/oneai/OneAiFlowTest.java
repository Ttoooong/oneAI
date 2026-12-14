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
 * 端到端主链路：注册 -> 建库 -> 文本入库 -> 检索 -> 流式对话 -> 消息留痕。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class OneAiFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 主链路可完整跑通() {
        String token = register();
        String kbId = createKnowledgeBase(token);
        ingest(token, kbId);
        search(token, kbId);

        String sessionId = createSession(token);
        String stream = chat(token, sessionId, kbId);
        assertThat(stream).contains("event:citations").contains("event:delta").contains("event:done");

        ResponseEntity<Map> messages = rest.exchange("/api/v1/chat/sessions/" + sessionId + "/messages",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        assertThat(messages.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> data = (List<Map<String, Object>>) messages.getBody().get("data");
        assertThat(data).hasSize(2);
        assertThat(data.get(0).get("role")).isEqualTo("user");
        assertThat(data.get(1).get("role")).isEqualTo("assistant");
        assertThat(String.valueOf(data.get(1).get("content"))).isNotEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void 无令牌访问业务接口应返回401() {
        ResponseEntity<Map> response = rest.getForEntity("/api/v1/knowledge-bases", Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().get("success")).isEqualTo(false);
        Map<String, Object> error = (Map<String, Object>) response.getBody().get("error");
        assertThat(error.get("type")).isEqualTo("UNAUTHORIZED");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 不同租户的数据互相不可见() {
        String tokenA = registerWith("a-" + System.nanoTime() + "@example.com", "租户A");
        String tokenB = registerWith("b-" + System.nanoTime() + "@example.com", "租户B");
        String kbId = createKnowledgeBase(tokenA);
        ingest(tokenA, kbId);

        ResponseEntity<Map> listB = rest.exchange("/api/v1/knowledge-bases", HttpMethod.GET,
                new HttpEntity<>(headers(tokenB)), Map.class);
        List<Map<String, Object>> kbs = (List<Map<String, Object>>) listB.getBody().get("data");
        assertThat(kbs).isEmpty();

        ResponseEntity<Map> searchB = rest.exchange("/api/v1/knowledge-bases/" + kbId + "/search",
                HttpMethod.POST, new HttpEntity<>(Map.of("query", "退款", "topK", 3), headers(tokenB)),
                Map.class);
        assertThat(searchB.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @SuppressWarnings("unchecked")
    void API_Key_可访问业务接口() {
        String token = register();
        ResponseEntity<Map> created = rest.exchange("/api/v1/api-keys", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "集成测试 Key"), headers(token)), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) created.getBody().get("data");
        String plainKey = String.valueOf(data.get("plainKey"));
        assertThat(plainKey).startsWith("oai_");

        HttpHeaders keyHeaders = new HttpHeaders();
        keyHeaders.setBearerAuth(plainKey);
        ResponseEntity<Map> list = rest.exchange("/api/v1/knowledge-bases", HttpMethod.GET,
                new HttpEntity<>(keyHeaders), Map.class);
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody().get("success")).isEqualTo(true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 访问不存在的接口应返回404而不是500() {
        String token = register();
        ResponseEntity<Map> response = rest.exchange("/api/v1/not-exists", HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().get("success")).isEqualTo(false);
        Map<String, Object> error = (Map<String, Object>) response.getBody().get("error");
        assertThat(error.get("type")).isEqualTo("NOT_FOUND");
    }

    private String register() {
        return registerWith("owner-" + System.nanoTime() + "@example.com", "示例工作空间");
    }

    @SuppressWarnings("unchecked")
    private String registerWith(String email, String tenantName) {
        ResponseEntity<Map> response = rest.postForEntity("/api/v1/auth/register",
                Map.of("email", email, "password", "password123", "tenantName", tenantName), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) response.getBody().get("data");
        return String.valueOf(data.get("token"));
    }

    @SuppressWarnings("unchecked")
    private String createKnowledgeBase(String token) {
        ResponseEntity<Map> response = rest.exchange("/api/v1/knowledge-bases", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "售后知识库", "description", "客服问答资料"),
                        headers(token)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) response.getBody().get("data");
        return String.valueOf(data.get("id"));
    }

    @SuppressWarnings("unchecked")
    private void ingest(String token, String kbId) {
        String content = "退款政策：购买后 7 天内支持无理由退款。"
                + "退款申请需提供订单号，审核通过后 3 个工作日内原路退回。"
                + "会员订阅类商品不支持退款。";
        ResponseEntity<Map> response = rest.exchange(
                "/api/v1/knowledge-bases/" + kbId + "/documents/text", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "退款政策", "content", content), headers(token)),
                Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) response.getBody().get("data");
        assertThat(data.get("status")).isEqualTo("READY");
        assertThat(((Number) data.get("chunkCount")).intValue()).isGreaterThanOrEqualTo(1);
    }

    @SuppressWarnings("unchecked")
    private void search(String token, String kbId) {
        ResponseEntity<Map> response = rest.exchange(
                "/api/v1/knowledge-bases/" + kbId + "/search", HttpMethod.POST,
                new HttpEntity<>(Map.of("query", "退款", "topK", 3), headers(token)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) response.getBody().get("data");
        List<Map<String, Object>> hits = (List<Map<String, Object>>) data.get("hits");
        assertThat(hits).isNotEmpty();
        assertThat(String.valueOf(hits.get(0).get("content"))).contains("退款");
    }

    @SuppressWarnings("unchecked")
    private String createSession(String token) {
        ResponseEntity<Map> response = rest.exchange("/api/v1/chat/sessions", HttpMethod.POST,
                new HttpEntity<>(Map.of("title", "退款咨询"), headers(token)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) response.getBody().get("data");
        return String.valueOf(data.get("id"));
    }

    private String chat(String token, String sessionId, String kbId) {
        HttpHeaders headers = headers(token);
        headers.setAccept(List.of(MediaType.TEXT_EVENT_STREAM));
        ResponseEntity<String> response = rest.exchange("/api/v1/chat/completions", HttpMethod.POST,
                new HttpEntity<>(Map.of("sessionId", sessionId,
                        "knowledgeBaseIds", List.of(kbId),
                        "message", "退款政策是什么？"), headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private HttpHeaders headers(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }
}
