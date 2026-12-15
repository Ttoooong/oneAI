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
 * 知识库异步训练任务：提交、进度与完成状态。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class TrainingQueueTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 异步重训任务可查询进度直至完成() throws InterruptedException {
        String token = register();
        Map<String, Object> kb = post(token, "/api/v1/knowledge-bases",
                Map.of("name", "异步训练库", "description", "训练队列验证"));
        String kbId = String.valueOf(kb.get("id"));
        Map<String, Object> document = post(token,
                "/api/v1/knowledge-bases/" + kbId + "/documents/text",
                Map.of("name", "退款说明",
                        "content", "退款申请提交后 1 个工作日内审核，审核通过后 3 到 5 个工作日原路退回。"));
        String documentId = String.valueOf(document.get("id"));

        Map<String, Object> job = post(token,
                "/api/v1/knowledge-bases/" + kbId + "/documents/" + documentId + "/training-jobs", Map.of());
        assertThat(job.get("status")).isIn("QUEUED", "RUNNING", "SUCCESS");

        String status = "";
        for (int i = 0; i < 40; i++) {
            Thread.sleep(250);
            ResponseEntity<Map> jobs = rest.exchange("/api/v1/knowledge-bases/" + kbId + "/training-jobs",
                    HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
            List<Map<String, Object>> list = (List<Map<String, Object>>) jobs.getBody().get("data");
            assertThat(list).isNotEmpty();
            status = String.valueOf(list.get(0).get("status"));
            if ("SUCCESS".equals(status) || "FAILED".equals(status)) {
                break;
            }
        }
        assertThat(status).isEqualTo("SUCCESS");

        ResponseEntity<Map> documents = rest.exchange(
                "/api/v1/knowledge-bases/" + kbId + "/documents", HttpMethod.GET,
                new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> docs = (List<Map<String, Object>>) documents.getBody().get("data");
        assertThat(docs.get(0).get("status")).isEqualTo("READY");
        assertThat(((Number) docs.get(0).get("chunkCount")).intValue()).isGreaterThan(0);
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
                "email", "training-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "训练空间"), Map.class);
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
