package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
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
 * 数据集能力：目录树移动、PDF 页码引用、图片占位分块、标注纠错回流与网页数据源管理。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class KbDatasetFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 目录树移动与PDF页码及标注纠错回流() throws Exception {
        String token = register();
        String folderId = String.valueOf(post(token, "/api/v1/knowledge-bases",
                Map.of("name", "售后资料", "type", "FOLDER")).get("id"));
        Map<String, Object> dataset = post(token, "/api/v1/knowledge-bases",
                Map.of("name", "退款政策", "type", "DATASET", "parentId", folderId));
        String kbId = String.valueOf(dataset.get("id"));
        assertThat(dataset.get("parentId")).isEqualTo(folderId);

        ResponseEntity<Map> moved = rest.exchange("/api/v1/knowledge-bases/" + kbId + "/move?parentId=",
                HttpMethod.PUT, new HttpEntity<>(null, headers(token)), Map.class);
        assertThat(moved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<String, Object>) moved.getBody().get("data")).get("parentId")).isNull();

        // PDF 两页：分块应带页码
        String fileId = upload(token, "policy.pdf", "application/pdf", samplePdf());
        Map<String, Object> document = post(token, "/api/v1/knowledge-bases/" + kbId + "/documents/file",
                Map.of("fileId", fileId));
        String documentId = String.valueOf(document.get("id"));
        ResponseEntity<Map> chunkResponse = rest.exchange(
                "/api/v1/knowledge-bases/" + kbId + "/documents/" + documentId + "/chunks",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> chunks = (List<Map<String, Object>>) chunkResponse.getBody().get("data");
        assertThat(chunks).isNotEmpty();
        assertThat(chunks).extracting(item -> item.get("pageNo")).contains(1, 2);

        // 标注纠错：提交后管理员采纳，分块内容被替换
        String chunkId = String.valueOf(chunks.get(0).get("id"));
        Map<String, Object> annotation = post(token, "/api/v1/knowledge-bases/" + kbId + "/annotations",
                Map.of("chunkId", chunkId, "question", "退款多久到账", "correction", "退款 3 个工作日内到账。"));
        String annotationId = String.valueOf(annotation.get("id"));
        ResponseEntity<Map> applied = rest.exchange(
                "/api/v1/knowledge-bases/" + kbId + "/annotations/" + annotationId + "/apply",
                HttpMethod.POST, new HttpEntity<>(null, headers(token)), Map.class);
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<String, Object>) applied.getBody().get("data")).get("status")).isEqualTo("APPLIED");

        ResponseEntity<Map> after = rest.exchange(
                "/api/v1/knowledge-bases/" + kbId + "/documents/" + documentId + "/chunks",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        List<Map<String, Object>> updated = (List<Map<String, Object>>) after.getBody().get("data");
        assertThat(updated.stream().filter(item -> chunkId.equals(item.get("id"))).findFirst()
                .orElseThrow().get("content")).isEqualTo("退款 3 个工作日内到账。");

        // 图片：生成占位分块而不是上传失败
        String imageId = upload(token, "refund.png", "image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G'});
        Map<String, Object> imageDoc = post(token, "/api/v1/knowledge-bases/" + kbId + "/documents/file",
                Map.of("fileId", imageId));
        assertThat(((Number) imageDoc.get("chunkCount")).intValue()).isEqualTo(1);

        // 网页数据源：创建与列表（不触发真实抓取）
        Map<String, Object> source = post(token, "/api/v1/knowledge-bases/" + kbId + "/web-sources",
                Map.of("url", "https://example.com/docs", "intervalMinutes", 60));
        assertThat(source.get("lastStatus")).isEqualTo("PENDING");
        ResponseEntity<Map> sources = rest.exchange("/api/v1/knowledge-bases/" + kbId + "/web-sources",
                HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
        assertThat((List<Map<String, Object>>) sources.getBody().get("data")).hasSize(1);
    }

    private byte[] samplePdf() throws Exception {
        try (PDDocument document = new PDDocument()) {
            for (String text : List.of("Refund policy page one.", "Refund policy page two.")) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(PDType1Font.HELVETICA, 12);
                    content.newLineAtOffset(72, 700);
                    content.showText(text);
                    content.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    @SuppressWarnings("unchecked")
    private String upload(String token, String filename, String contentType, byte[] bytes) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(bytes) {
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
                "email", "dataset-" + System.nanoTime() + "@example.com",
                "password", "password123",
                "tenantName", "数据集工作空间"), Map.class);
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
