package com.oneai.account;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * JWT 签发与校验（HS256）。
 */
@Component
public class JwtService {

    /**
     * 仓库里出现过的占位密钥。这些值一旦泄漏到生产环境，
     * 任何人都能伪造出任意租户 OWNER 的令牌，必须拒绝启动。
     */
    private static final List<String> FORBIDDEN_SECRETS = List.of(
            "dev-only-secret-change-in-production-32bytes",
            "dev-local-secret-change-me-32bytes-minimum",
            "local-integration-secret-32bytes-minimum");

    private final SecretKey key;
    private final Duration ttl;

    public JwtService(@Value("${oneai.security.jwt-secret}") String secret,
                      @Value("${oneai.security.jwt-ttl-hours:72}") long ttlHours,
                      @Value("${spring.profiles.active:default}") String activeProfile) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("oneai.security.jwt-secret 至少需要 32 字节");
        }
        // dev profile 允许用固定的本地密钥；其余环境一律拒绝占位值。
        boolean devProfile = List.of("dev", "local", "test").contains(activeProfile);
        if (!devProfile && FORBIDDEN_SECRETS.contains(secret)) {
            throw new IllegalStateException(
                    "oneai.security.jwt-secret 仍是仓库内置的占位值，请通过环境变量 ONEAI_JWT_SECRET 注入自己的密钥");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.ttl = Duration.ofHours(ttlHours);
    }

    public String issue(String userId, String tenantId, String role) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId)
                .claim("tid", tenantId)
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(key)
                .compact();
    }

    public AuthenticatedUser parse(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return new AuthenticatedUser(
                claims.getSubject(),
                claims.get("tid", String.class),
                claims.get("role", String.class),
                false);
    }
}
