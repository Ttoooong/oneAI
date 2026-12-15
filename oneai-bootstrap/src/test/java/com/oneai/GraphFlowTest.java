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
 * 知识图谱：规则抽取、图谱查看、增强检索与租户隔离。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GraphFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 文本抽取入库后可查看邻居并检索到原文片段() {
        Tenant tenant = register("图谱空间");
        String kbId = createKb(tenant.token(), "图谱知识库");

        ResponseEntity<Map> ingest = rest.exchange(base(kbId) + "/ingest", HttpMethod.POST,
                new HttpEntity<>(Map.of("text",
                        "向量数据库 是一种数据库。RAG 依赖 向量数据库。知识图谱 包含 实体和关系。"),
                        jsonHeaders(tenant.token())), Map.class);
        assertThat(ingest.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> ingestData = data(ingest);
        assertThat(((Number) ingestData.get("entities")).intValue()).isGreaterThanOrEqualTo(3);
        assertThat(((Number) ingestData.get("relations")).intValue()).isGreaterThanOrEqualTo(1);

        ResponseEntity<Map> graph = rest.exchange(base(kbId), HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(tenant.token())), Map.class);
        Map<String, Object> graphData = data(graph);
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) graphData.get("nodes");
        assertThat(nodes).extracting(node -> node.get("name")).contains("向量数据库");

        List<Map<String, Object>> edges = (List<Map<String, Object>>) graphData.get("edges");
        assertThat(edges).extracting(edge -> edge.get("type")).contains("DEPENDS_ON");

        ResponseEntity<Map> search = rest.exchange(base(kbId) + "/search", HttpMethod.POST,
                new HttpEntity<>(Map.of("query", "向量数据库", "depth", 2),
                        jsonHeaders(tenant.token())), Map.class);
        assertThat(search.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> searchData = data(search);
        assertThat((List<Map<String, Object>>) searchData.get("nodes")).isNotEmpty();
        assertThat((List<Map<String, Object>>) searchData.get("edges")).isNotEmpty();

        ResponseEntity<Map> stats = rest.exchange(base(kbId) + "/stats", HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(tenant.token())), Map.class);
        assertThat(((Number) data(stats).get("nodeCount")).longValue()).isGreaterThan(0);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 文档分块抽取与图谱清理() {
        Tenant tenant = register("图谱文档空间");
        String kbId = createKb(tenant.token(), "文档图谱库");

        ResponseEntity<Map> document = rest.exchange("/api/v1/knowledge-bases/" + kbId + "/documents/text",
                HttpMethod.POST, new HttpEntity<>(Map.of(
                        "name", "产品说明",
                        "content", "智能客服 支持 多轮对话。多轮对话 依赖 会话记忆。"),
                        jsonHeaders(tenant.token())), Map.class);
        assertThat(document.getStatusCode()).isEqualTo(HttpStatus.OK);
        String documentId = String.valueOf(data(document).get("id"));

        ResponseEntity<Map> ingest = rest.exchange(base(kbId) + "/ingest", HttpMethod.POST,
                new HttpEntity<>(Map.of("documentId", documentId), jsonHeaders(tenant.token())), Map.class);
        assertThat(ingest.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) data(ingest).get("entities")).intValue()).isGreaterThan(0);

        ResponseEntity<Map> search = rest.exchange(base(kbId) + "/search", HttpMethod.POST,
                new HttpEntity<>(Map.of("query", "智能客服", "depth", 1),
                        jsonHeaders(tenant.token())), Map.class);
        List<Map<String, Object>> snippets =
                (List<Map<String, Object>>) data(search).get("snippets");
        assertThat(snippets).isNotEmpty();
        assertThat(String.valueOf(snippets.get(0).get("content"))).contains("智能客服");

        ResponseEntity<Map> deleted = rest.exchange(base(kbId), HttpMethod.DELETE,
                new HttpEntity<>(jsonHeaders(tenant.token())), Map.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> stats = rest.exchange(base(kbId) + "/stats", HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(tenant.token())), Map.class);
        assertThat(((Number) data(stats).get("nodeCount")).longValue()).isZero();
        assertThat(((Number) data(stats).get("edgeCount")).longValue()).isZero();
    }

    @Test
    void 跨租户访问图谱返回404() {
        Tenant owner = register("图谱拥有者");
        String kbId = createKb(owner.token(), "私有图谱库");
        rest.exchange(base(kbId) + "/ingest", HttpMethod.POST,
                new HttpEntity<>(Map.of("text", "甲 依赖 乙"), jsonHeaders(owner.token())), Map.class);

        Tenant other = register("图谱旁观者");
        ResponseEntity<Map> search = rest.exchange(base(kbId) + "/search", HttpMethod.POST,
                new HttpEntity<>(Map.of("query", "甲"), jsonHeaders(other.token())), Map.class);
        assertThat(search.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<Map> graph = rest.exchange(base(kbId), HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(other.token())), Map.class);
        assertThat(graph.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private static String base(String kbId) {
        return "/api/v1/knowledge-bases/" + kbId + "/graph";
    }

    @SuppressWarnings("unchecked")
    private String createKb(String token, String name) {
        ResponseEntity<Map> created = rest.exchange("/api/v1/knowledge-bases", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", name), jsonHeaders(token)), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        return String.valueOf(data(created).get("id"));
    }

    private record Tenant(String token) {
    }

    @SuppressWarnings("unchecked")
    private Tenant register(String tenantName) {
        String email = "graph-" + System.nanoTime() + "@example.com";
        ResponseEntity<Map> registered = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "password123", "tenantName", tenantName), Map.class);
        Map<String, Object> auth = (Map<String, Object>) registered.getBody().get("data");
        return new Tenant(String.valueOf(auth.get("token")));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(ResponseEntity<Map> response) {
        return (Map<String, Object>) response.getBody().get("data");
    }

    private static HttpHeaders jsonHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }
}
