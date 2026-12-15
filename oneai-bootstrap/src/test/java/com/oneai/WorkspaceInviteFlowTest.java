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
 * 多工作空间与邀请链接：链接预览、凭链接注册加入、已登录用户接受邀请、工作空间切换。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WorkspaceInviteFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void 邀请链接可注册加入并切换工作空间() {
        String ownerEmail = "owner-" + System.nanoTime() + "@example.com";
        Map<String, Object> ownerAuth = register(ownerEmail, "主工作空间");
        String ownerToken = String.valueOf(ownerAuth.get("token"));
        String ownerTenantId = String.valueOf(((Map<String, Object>) ownerAuth.get("tenant")).get("id"));

        Map<String, Object> invite = post(ownerToken, "/api/v1/tenant/invites",
                Map.of("role", "MEMBER", "expiresInDays", 7));
        String token = String.valueOf(invite.get("token"));
        assertThat(String.valueOf(invite.get("invitePath"))).contains(token);

        ResponseEntity<Map> preview = rest.getForEntity("/api/v1/public/invites/" + token, Map.class);
        assertThat(preview.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> previewData = (Map<String, Object>) preview.getBody().get("data");
        assertThat(previewData.get("valid")).isEqualTo(true);
        assertThat(previewData.get("tenantName")).isEqualTo("主工作空间");

        // 新用户凭邀请链接注册，不填写工作空间名称也能加入已有空间
        String memberToken = registerWithInvite("member-" + System.nanoTime() + "@example.com", token,
                ownerTenantId);

        ResponseEntity<Map> workspaces = rest.exchange("/api/v1/tenant/workspaces", HttpMethod.GET,
                new HttpEntity<>(headers(memberToken)), Map.class);
        List<Map<String, Object>> list = (List<Map<String, Object>>) workspaces.getBody().get("data");
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("tenantId")).isEqualTo(ownerTenantId);
        assertThat(list.get(0).get("role")).isEqualTo("MEMBER");

        // 另一个工作空间的管理员定向邀请 owner，owner 接受后拥有第二个工作空间
        Map<String, Object> otherAuth = register("other-" + System.nanoTime() + "@example.com", "第二空间");
        String otherToken = String.valueOf(otherAuth.get("token"));
        String otherTenantId = String.valueOf(((Map<String, Object>) otherAuth.get("tenant")).get("id"));
        Map<String, Object> targeted = post(otherToken, "/api/v1/tenant/invites",
                Map.of("role", "ADMIN", "expiresInDays", 7, "email", ownerEmail));
        ResponseEntity<Map> accepted = rest.exchange(
                "/api/v1/tenant/invites/" + targeted.get("token") + "/accept",
                HttpMethod.POST, new HttpEntity<>(headers(ownerToken)), Map.class);
        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> ownerWorkspaces = rest.exchange("/api/v1/tenant/workspaces", HttpMethod.GET,
                new HttpEntity<>(headers(ownerToken)), Map.class);
        assertThat(((List<Map<String, Object>>) ownerWorkspaces.getBody().get("data"))).hasSize(2);

        ResponseEntity<Map> switched = rest.exchange(
                "/api/v1/tenant/workspaces/" + otherTenantId + "/switch",
                HttpMethod.POST, new HttpEntity<>(headers(ownerToken)), Map.class);
        assertThat(switched.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> switchedData = (Map<String, Object>) switched.getBody().get("data");
        assertThat(((Map<String, Object>) switchedData.get("tenant")).get("id")).isEqualTo(otherTenantId);
        assertThat(((Map<String, Object>) switchedData.get("user")).get("role")).isEqualTo("ADMIN");
        String switchedToken = String.valueOf(switchedData.get("token"));
        assertThat(switchedToken).isNotBlank();
    }

    @SuppressWarnings("unchecked")
    private String registerWithInvite(String email, String inviteToken, String expectedTenantId) {
        ResponseEntity<Map> response = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "password123", "inviteToken", inviteToken), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = (Map<String, Object>) response.getBody().get("data");
        Map<String, Object> tenant = (Map<String, Object>) data.get("tenant");
        assertThat(tenant.get("id")).isEqualTo(expectedTenantId);
        return String.valueOf(data.get("token"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> register(String email, String tenantName) {
        ResponseEntity<Map> response = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "password123", "tenantName", tenantName), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (Map<String, Object>) response.getBody().get("data");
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
}
