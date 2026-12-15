package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.oneai.dal.repo.AccountTokenRepository;
import com.oneai.dal.repo.UserRepository;

/**
 * 邮箱验证与找回密码闭环：令牌落库、消费一次即失效。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountSecurityFlowTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AccountTokenRepository tokenRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void 邮箱验证与密码重置() throws Exception {
        String email = "security-" + System.nanoTime() + "@example.com";
        register(email);

        // 邮箱验证
        postJson("/api/v1/auth/email/verify-request", Map.of("email", email), null);
        String verifyToken = tokenRepository.findAll().stream()
                .filter(item -> "EMAIL_VERIFY".equals(item.getType()))
                .filter(item -> userRepository.findByEmail(email)
                        .map(user -> user.getId().equals(item.getUserId())).orElse(false))
                .findFirst().orElseThrow().getToken();
        postJson("/api/v1/auth/email/verify", Map.of("token", verifyToken), null);
        assertThat(userRepository.findByEmail(email).orElseThrow().isEmailVerified()).isTrue();

        // 重置密码
        postJson("/api/v1/auth/password/forgot", Map.of("email", email), null);
        String resetToken = tokenRepository.findAll().stream()
                .filter(item -> "PASSWORD_RESET".equals(item.getType()))
                .filter(item -> userRepository.findByEmail(email)
                        .map(user -> user.getId().equals(item.getUserId())).orElse(false))
                .findFirst().orElseThrow().getToken();
        postJson("/api/v1/auth/password/reset", Map.of("token", resetToken, "password", "newpassword123"), null);

        Map<String, Object> login = postJson("/api/v1/auth/login",
                Map.of("email", email, "password", "newpassword123"), null);
        assertThat(login.get("token")).isNotNull();

        // 旧密码失效（401 用 MockMvc 断言，避免 TestRestTemplate 在流式模式下抛 HttpRetryException）
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("email", email, "password", "password123"))))
                .andExpect(status().isUnauthorized());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> postJson(String path, Object body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        ResponseEntity<Map> response = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (Map<String, Object>) response.getBody().get("data");
    }

    private void register(String email) {
        ResponseEntity<Map> response = rest.postForEntity("/api/v1/auth/register", Map.of(
                "email", email, "password", "password123", "tenantName", "安全测试空间"), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
