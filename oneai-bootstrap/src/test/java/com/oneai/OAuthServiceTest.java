package com.oneai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.account.GithubOAuthProvider;
import com.oneai.account.OAuthProvider;
import com.oneai.account.OAuthService;
import com.oneai.account.OAuthUser;
import com.oneai.common.error.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * OAuth 提供方抽象：可替换实现 + GitHub 授权地址生成（不发起真实网络请求）。
 */
class OAuthServiceTest {

    @Test
    void 可通过替换提供方实现完成授权与换取用户() {
        OAuthProvider fake = new OAuthProvider() {
            @Override
            public String name() {
                return "mock";
            }

            @Override
            public boolean enabled() {
                return true;
            }

            @Override
            public String authorizeUrl(String state) {
                return "https://mock.example.com/auth?state=" + state;
            }

            @Override
            public OAuthUser exchange(String code) {
                return new OAuthUser("1", "mock@example.com", "Mock 用户");
            }
        };
        OAuthService service = new OAuthService(List.of(fake));
        assertThat(service.authorizeUrl("mock", "abc")).contains("state=abc");
        assertThat(service.exchange("mock", "code").email()).isEqualTo("mock@example.com");
        assertThatThrownBy(() -> service.authorizeUrl("unknown", "abc"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("不支持");
    }

    @Test
    void GitHub授权地址包含客户端与回调地址() {
        GithubOAuthProvider provider = new GithubOAuthProvider("client-1", "secret",
                "http://localhost:5173/oauth/callback", new ObjectMapper());
        assertThat(provider.enabled()).isTrue();
        assertThat(provider.authorizeUrl("state-1"))
                .contains("client_id=client-1")
                .contains("state=state-1")
                .contains("redirect_uri=http%3A%2F%2Flocalhost%3A5173%2Foauth%2Fcallback");
    }
}
