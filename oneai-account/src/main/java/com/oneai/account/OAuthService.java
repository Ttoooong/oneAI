package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.contract.auth.AuthDtos.AuthView;
import com.oneai.contract.auth.AuthDtos.OAuthUrlView;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * 第三方登录编排：state 防重放（10 分钟有效），登录成功后复用账号服务签发 JWT。
 */
@Service
public class OAuthService {

    private static final Duration STATE_TTL = Duration.ofMinutes(10);
    private static final String ALPHABET =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int STATE_LENGTH = 32;

    private final Map<String, OAuthProvider> providers = new LinkedHashMap<>();
    private final Map<String, Instant> states = new ConcurrentHashMap<>();
    private final AuthService authService;
    private final SecureRandom random = new SecureRandom();

    public OAuthService(List<OAuthProvider> providers, AuthService authService) {
        providers.forEach(provider -> this.providers.put(provider.name(), provider));
        this.authService = authService;
    }

    public List<String> available() {
        return List.copyOf(providers.keySet());
    }

    public OAuthUrlView authorizeUrl(String providerName) {
        OAuthProvider provider = require(providerName);
        evictExpiredStates();
        String state = randomState();
        states.put(state, Instant.now());
        return new OAuthUrlView(provider.authorizeUrl(state), state);
    }

    public AuthView callback(String providerName, String code, String state) {
        OAuthProvider provider = require(providerName);
        validateState(state);
        OAuthUser user = provider.fetchUser(code);
        String email = user.email().strip().toLowerCase(Locale.ROOT);
        if (email.isBlank()) {
            // 拿不到可信邮箱时不能继续：否则第三方账号可能登录到别人的本地账号
            throw ApiException.validation("第三方账号未提供可用的已验证邮箱，请先在第三方平台验证邮箱");
        }
        return authService.oauthLogin(email, user.displayName());
    }

    /**
     * 清理过期的 state。
     *
     * <p>{@link #states} 只在回调时被移除，若用户发起授权后没有回调，
     * 记录就会一直留着。未鉴权的授权地址接口可以被反复调用，
     * 没有这道清理会让这张表无限增长。
     */
    private void evictExpiredStates() {
        Instant now = Instant.now();
        states.entrySet().removeIf(entry -> entry.getValue().plus(STATE_TTL).isBefore(now));
    }

    private void validateState(String state) {
        if (state == null || state.isBlank()) {
            throw ApiException.validation("缺少 OAuth state 参数");
        }
        Instant issuedAt = states.remove(state);
        if (issuedAt == null) {
            throw ApiException.validation("OAuth state 无效或已使用");
        }
        if (issuedAt.plus(STATE_TTL).isBefore(Instant.now())) {
            throw ApiException.validation("OAuth state 已过期，请重新登录");
        }
    }

    private OAuthProvider require(String providerName) {
        OAuthProvider provider = providers.get(providerName == null ? "" : providerName.toLowerCase(Locale.ROOT));
        if (provider == null) {
            throw ApiException.notFound("不支持的登录方式：" + providerName);
        }
        return provider;
    }

    private String randomState() {
        StringBuilder sb = new StringBuilder(STATE_LENGTH);
        for (int i = 0; i < STATE_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
