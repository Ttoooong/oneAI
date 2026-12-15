package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

/**
 * 工作空间成员、API Key 作用域、过期与吊销。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TenantFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @SuppressWarnings("unchecked")
    void 管理员可邀请成员并变更角色() {
        String owner = register("tenant-owner-");
        String guestEmail = "guest-" + System.nanoTime() + "@example.com";
        registerWithEmail(guestEmail);

        Map<String, Object> member = post(owner, "/api/v1/tenant/members",
                Map.of("email", guestEmail, "role", "MEMBER"));
        assertThat(member.get("role")).isEqualTo("MEMBER");
        String memberId = String.valueOf(member.get("id"));

        ResponseEntity<Map> list = rest.exchange("/api/v1/tenant/members", HttpMethod.GET,
                new HttpEntity<>(headers(owner)), Map.class);
        List<Map<String, Object>> members = (List<Map<String, Object>>) list.getBody().get("data");
        assertThat(members).hasSize(2);
        assertThat(members.get(0).get("role")).isEqualTo("OWNER");

        ResponseEntity<Map> changed = rest.exchange("/api/v1/tenant/members/" + memberId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("role", "ADMIN"), headers(owner)), Map.class);
        assertThat(((Map<String, Object>) changed.getBody().get("data")).get("role")).isEqualTo("ADMIN");

        ResponseEntity<Map> removed = rest.exchange("/api/v1/tenant/members/" + memberId, HttpMethod.DELETE,
                new HttpEntity<>(headers(owner)), Map.class);
        assertThat(removed.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void 邀请未注册邮箱返回404() {
        String owner = register("tenant-invite-");
        ResponseEntity<Map> response = rest.exchange("/api/v1/tenant/members", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", "nobody-" + System.nanoTime() + "@example.com",
                        "role", "MEMBER"), headers(owner)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @SuppressWarnings("unchecked")
    void APIKey作用域吊销与轮换() throws Exception {
        String token = register("apikey-");
        Map<String, Object> created = post(token, "/api/v1/api-keys", Map.of(
                "name", "只读对话密钥",
                "scopes", List.of("chat"),
                "expiresAt", Instant.now().plusSeconds(3600).toString()));
        String plainKey = String.valueOf(created.get("plainKey"));
        String keyId = String.valueOf(created.get("id"));
        assertThat(plainKey).startsWith("oai_");

        ResponseEntity<Map> chat = rest.exchange("/api/v1/chat/sessions", HttpMethod.POST,
                new HttpEntity<>(Map.of("title", "密钥会话"), apiKeyHeaders(plainKey)), Map.class);
        assertThat(chat.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> keys = rest.exchange("/api/v1/api-keys", HttpMethod.GET,
                new HttpEntity<>(apiKeyHeaders(plainKey)), Map.class);
        assertThat(keys.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<Map> rotated = rest.exchange("/api/v1/api-keys/" + keyId + "/rotate",
                HttpMethod.POST, new HttpEntity<>(headers(token)), Map.class);
        String newKey = String.valueOf(((Map<String, Object>) rotated.getBody().get("data")).get("plainKey"));
        assertThat(newKey).isNotEqualTo(plainKey);

        // 401 用 MockMvc 断言：HttpURLConnection 在流式 POST 收到 401 时无法读取响应
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/chat/sessions")
                        .header("Authorization", "Bearer " + plainKey)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized());

        ResponseEntity<Map> newAllowed = rest.exchange("/api/v1/chat/sessions", HttpMethod.POST,
                new HttpEntity<>(Map.of("title", "新密钥"), apiKeyHeaders(newKey)), Map.class);
        assertThat(newAllowed.getStatusCode()).isEqualTo(HttpStatus.OK);

        String newKeyId = String.valueOf(((Map<String, Object>) rotated.getBody().get("data")).get("id"));
        rest.exchange("/api/v1/api-keys/" + newKeyId + "/revoke",
                HttpMethod.POST, new HttpEntity<>(headers(token)), Map.class);
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/chat/sessions")
                        .header("Authorization", "Bearer " + newKey)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized());
    }

    private void registerWithEmail(String email) {
        ResponseEntity<Map> response = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "password123", "tenantName", "访客空间"), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private String register(String prefix) {
        return registerWithEmailAndToken(prefix + System.nanoTime() + "@example.com");
    }

    @SuppressWarnings("unchecked")
    private String registerWithEmailAndToken(String email) {
        ResponseEntity<Map> response = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "password123", "tenantName", "团队空间"), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return String.valueOf(((Map<String, Object>) response.getBody().get("data")).get("token"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> post(String token, String path, Map<String, Object> body) {
        ResponseEntity<Map> response = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers(token)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (Map<String, Object>) response.getBody().get("data");
    }

    private static HttpHeaders headers(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private static HttpHeaders apiKeyHeaders(String key) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(key);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }
}
