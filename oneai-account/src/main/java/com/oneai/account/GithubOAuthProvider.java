package com.oneai.account;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * GitHub OAuth：授权码换 token，再读取用户与主邮箱。
 * 未配置 client-id 时视为未启用，前端不会展示入口。
 */
@Component
public class GithubOAuthProvider implements OAuthProvider {

    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public GithubOAuthProvider(@Value("${oneai.oauth.github.client-id:}") String clientId,
                               @Value("${oneai.oauth.github.client-secret:}") String clientSecret,
                               @Value("${oneai.oauth.github.redirect-uri:http://localhost:5173/oauth/callback}")
                               String redirectUri,
                               ObjectMapper objectMapper) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.redirectUri = redirectUri;
        this.objectMapper = objectMapper;
    }

    @Override
    public String name() {
        return "github";
    }

    @Override
    public boolean enabled() {
        return clientId != null && !clientId.isBlank();
    }

    @Override
    public String authorizeUrl(String state) {
        return "https://github.com/login/oauth/authorize?client_id=" + encode(clientId)
                + "&redirect_uri=" + encode(redirectUri)
                + "&scope=user:email&state=" + encode(state);
    }

    @Override
    public OAuthUser exchange(String code) {
        if (!enabled()) {
            throw ApiException.validation("GitHub 登录未配置");
        }
        try {
            Map<String, String> payload = new LinkedHashMap<>();
            payload.put("client_id", clientId);
            payload.put("client_secret", clientSecret);
            payload.put("code", code);
            payload.put("redirect_uri", redirectUri);
            HttpRequest tokenRequest = HttpRequest.newBuilder(
                            URI.create("https://github.com/login/oauth/access_token"))
                    .timeout(Duration.ofSeconds(15))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();
            JsonNode tokenJson = objectMapper.readTree(send(tokenRequest));
            String accessToken = tokenJson.path("access_token").asText("");
            if (accessToken.isBlank()) {
                throw ApiException.validation("GitHub 授权失败：" + tokenJson.path("error_description").asText(""));
            }

            JsonNode user = objectMapper.readTree(send(get("https://api.github.com/user", accessToken)));
            String email = user.path("email").asText("");
            if (email.isBlank()) {
                JsonNode emails = objectMapper.readTree(
                        send(get("https://api.github.com/user/emails", accessToken)));
                for (JsonNode item : emails) {
                    if (item.path("primary").asBoolean(false) && item.path("verified").asBoolean(false)) {
                        email = item.path("email").asText("");
                        break;
                    }
                }
            }
            if (email.isBlank()) {
                throw ApiException.validation("GitHub 账号没有可用邮箱，请先在 GitHub 绑定邮箱");
            }
            return new OAuthUser(user.path("id").asText(""), email,
                    user.path("name").asText(user.path("login").asText("")));
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.upstream("GitHub 登录失败：" + ex.getMessage());
        }
    }

    private HttpRequest get(String url, String token) {
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json")
                .GET()
                .build();
    }

    private String send(HttpRequest request) throws Exception {
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw ApiException.upstream("GitHub 接口返回 " + response.statusCode());
        }
        return response.body();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
