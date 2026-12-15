package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.contract.apikey.ApiKeyDtos.ApiKeyView;
import com.oneai.contract.apikey.ApiKeyDtos.CreatedApiKeyView;
import com.oneai.dal.entity.ApiKeyEntity;
import com.oneai.dal.repo.ApiKeyRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 开放 API Key：生成、校验、吊销与轮换。只保存哈希，明文仅创建时返回一次。
 */
@Service
public class ApiKeyService {

    private static final String PREFIX = "oai_";
    private static final String ALPHABET =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int SECRET_LENGTH = 40;
    private static final Set<String> KNOWN_SCOPES = Set.of("chat", "kb", "studio", "admin");

    private final ApiKeyRepository apiKeyRepository;
    private final SecureRandom random = new SecureRandom();

    public ApiKeyService(ApiKeyRepository apiKeyRepository) {
        this.apiKeyRepository = apiKeyRepository;
    }

    @Transactional
    public CreatedApiKeyView create(String tenantId, String name, List<String> scopes, Instant expiresAt) {
        String normalized = normalizeScopes(scopes);
        if (expiresAt != null && expiresAt.isBefore(Instant.now())) {
            throw ApiException.validation("过期时间必须晚于当前时间");
        }
        String secret = randomSecret();
        String plainKey = PREFIX + secret;
        ApiKeyEntity entity = new ApiKeyEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setName(name.strip());
        entity.setKeyPrefix(plainKey.substring(0, PREFIX.length() + 6));
        entity.setKeyHash(sha256(plainKey));
        entity.setScopes(normalized);
        entity.setExpiresAt(expiresAt);
        entity.setEnabled(true);
        entity.setCreatedAt(Instant.now());
        apiKeyRepository.save(entity);
        return new CreatedApiKeyView(entity.getId(), entity.getName(), entity.getKeyPrefix(), plainKey,
                splitScopes(entity.getScopes()), entity.getExpiresAt(), entity.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<ApiKeyView> list(String tenantId) {
        return apiKeyRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(ApiKeyService::toView)
                .toList();
    }

    @Transactional
    public void revoke(String tenantId, String keyId) {
        ApiKeyEntity entity = require(tenantId, keyId);
        entity.setEnabled(false);
        apiKeyRepository.save(entity);
    }

    /** 轮换：生成新密钥并立即吊销旧密钥，作用域与过期时间保持不变。 */
    @Transactional
    public CreatedApiKeyView rotate(String tenantId, String keyId) {
        ApiKeyEntity old = require(tenantId, keyId);
        CreatedApiKeyView created = create(tenantId, old.getName(), splitScopes(old.getScopes()),
                old.getExpiresAt());
        old.setEnabled(false);
        apiKeyRepository.save(old);
        return created;
    }

    @Transactional
    public Optional<AuthenticatedUser> authenticate(String plainKey) {
        if (plainKey == null || !plainKey.startsWith(PREFIX)) {
            return Optional.empty();
        }
        Optional<ApiKeyEntity> found = apiKeyRepository.findByKeyHash(sha256(plainKey));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        ApiKeyEntity entity = found.get();
        if (Boolean.FALSE.equals(entity.getEnabled())) {
            return Optional.empty();
        }
        if (entity.getExpiresAt() != null && entity.getExpiresAt().isBefore(Instant.now())) {
            return Optional.empty();
        }
        entity.setLastUsedAt(Instant.now());
        apiKeyRepository.save(entity);
        return Optional.of(new AuthenticatedUser(null, entity.getTenantId(), "SERVICE", true,
                new LinkedHashSet<>(splitScopes(entity.getScopes()))));
    }

    private ApiKeyEntity require(String tenantId, String keyId) {
        return apiKeyRepository.findById(keyId)
                .filter(key -> key.getTenantId().equals(tenantId))
                .orElseThrow(() -> ApiException.notFound("API Key 不存在"));
    }

    private static String normalizeScopes(List<String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return null;
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String scope : scopes) {
            String value = scope == null ? "" : scope.strip().toLowerCase(Locale.ROOT);
            if (value.isEmpty()) {
                continue;
            }
            if (!KNOWN_SCOPES.contains(value)) {
                throw ApiException.validation("不支持的作用域：" + scope);
            }
            normalized.add(value);
        }
        return normalized.isEmpty() ? null : String.join(",", normalized);
    }

    private static List<String> splitScopes(String scopes) {
        if (scopes == null || scopes.isBlank()) {
            return List.of();
        }
        return Arrays.stream(scopes.split(",")).map(String::strip).filter(item -> !item.isEmpty()).toList();
    }

    private static ApiKeyView toView(ApiKeyEntity entity) {
        return new ApiKeyView(entity.getId(), entity.getName(), entity.getKeyPrefix(),
                splitScopes(entity.getScopes()), entity.getExpiresAt(),
                !Boolean.FALSE.equals(entity.getEnabled()), entity.getCreatedAt(), entity.getLastUsedAt());
    }

    private String randomSecret() {
        StringBuilder sb = new StringBuilder(SECRET_LENGTH);
        for (int i = 0; i < SECRET_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
