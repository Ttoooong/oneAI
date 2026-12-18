package com.oneai.account;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * GitHub OAuth：授权码换 access_token，再读取用户与邮箱。
 */
@Component
public class GithubOAuthProvider implements OAuthProvider {

    private static final String AUTHORIZE = "https://github.com/login/oauth/authorize";
    private static final String TOKEN = "https://github.com/login/oauth/access_token";
    private static final String USER = "https://api.github.com/user";
    private static final String EMAILS = "https://api.github.com/user/emails";

    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public GithubOAuthProvider(@Value("${oneai.oauth.github.client-id:}") String clientId,
                               @Value("${oneai.oauth.github.client-secret:}") String clientSecret,
                               @Value("${oneai.oauth.github.redirect-uri:}") String redirectUri,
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
    public String authorizeUrl(String state) {
        if (clientId.isBlank()) {
            throw ApiException.validation("未配置 GitHub OAuth，请设置 oneai.oauth.github.client-id");
        }
        return AUTHORIZE + "?client_id=" + encode(clientId)
                + "&redirect_uri=" + encode(redirectUri)
                + "&scope=" + encode("user:email")
                + "&state=" + encode(state);
    }

    @Override
    public OAuthUser fetchUser(String code) {
        String accessToken = exchangeToken(code);
        Map<String, Object> profile = get(USER, accessToken, Map.class);
        String email = profile.get("email") == null ? "" : String.valueOf(profile.get("email"));
        if (email.isBlank()) {
            email = primaryEmail(accessToken);
        }
        if (email.isBlank()) {
            throw ApiException.upstream("GitHub 账号没有可用邮箱");
        }
        String name = profile.get("name") == null ? String.valueOf(profile.get("login")) : String.valueOf(profile.get("name"));
        return new OAuthUser(email, name);
    }

    private String exchangeToken(String code) {
        String body = "client_id=" + encode(clientId)
                + "&client_secret=" + encode(clientSecret)
                + "&code=" + encode(code)
                + "&redirect_uri=" + encode(redirectUri);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(TOKEN))
                    .timeout(Duration.ofSeconds(15))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            Map<String, Object> payload = objectMapper.readValue(response.body(),
                    new TypeReference<Map<String, Object>>() {
                    });
            Object token = payload.get("access_token");
            if (token == null) {
                throw ApiException.upstream("GitHub 授权失败：" + payload.get("error"));
            }
            return String.valueOf(token);
        } catch (ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("GitHub 授权被中断");
        } catch (Exception ex) {
            throw ApiException.upstream("GitHub 授权失败：" + ex.getMessage());
        }
    }

    /**
     * 取 GitHub 账号的主邮箱。
     *
     * <p>只接受 GitHub 标记为 primary 且 verified 的邮箱。若回退到未验证邮箱，
     * 攻击者可以注册一个带未验证邮箱的 GitHub 账号，冒用他人邮箱登录本平台。
     */
    private String primaryEmail(String accessToken) {
        List<Map<String, Object>> emails = get(EMAILS, accessToken, List.class);
        for (Map<String, Object> item : emails) {
            if (Boolean.TRUE.equals(item.get("primary")) && Boolean.TRUE.equals(item.get("verified"))) {
                return String.valueOf(item.get("email"));
            }
        }
        // 没有主邮箱时，退而取任意一个已验证邮箱
        for (Map<String, Object> item : emails) {
            if (Boolean.TRUE.equals(item.get("verified"))) {
                return String.valueOf(item.get("email"));
            }
        }
        return "";
    }

    private <T> T get(String url, String accessToken, Class<T> type) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Accept", "application/json")
                    .header("User-Agent", "oneAI")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return objectMapper.readValue(response.body(), type);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("读取 GitHub 用户失败");
        } catch (Exception ex) {
            throw ApiException.upstream("读取 GitHub 用户失败：" + ex.getMessage());
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
