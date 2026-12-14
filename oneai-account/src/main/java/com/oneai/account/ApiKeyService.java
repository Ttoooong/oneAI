package com.oneai.account;

import com.oneai.dal.entity.ApiKeyEntity;
import com.oneai.dal.repo.ApiKeyRepository;
import com.oneai.contract.apikey.ApiKeyDtos.ApiKeyView;
import com.oneai.contract.apikey.ApiKeyDtos.CreatedApiKeyView;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 开放 API Key：生成、校验、列表。只保存哈希，明文仅创建时返回一次。
 */
@Service
public class ApiKeyService {

    private static final String PREFIX = "oai_";
    private static final String ALPHABET =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int SECRET_LENGTH = 40;

    private final ApiKeyRepository apiKeyRepository;
    private final SecureRandom random = new SecureRandom();

    public ApiKeyService(ApiKeyRepository apiKeyRepository) {
        this.apiKeyRepository = apiKeyRepository;
    }

    @Transactional
    public CreatedApiKeyView create(String tenantId, String name) {
        String secret = randomSecret();
        String plainKey = PREFIX + secret;
        ApiKeyEntity entity = new ApiKeyEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setName(name.strip());
        entity.setKeyPrefix(plainKey.substring(0, PREFIX.length() + 6));
        entity.setKeyHash(sha256(plainKey));
        entity.setCreatedAt(Instant.now());
        apiKeyRepository.save(entity);
        return new CreatedApiKeyView(entity.getId(), entity.getName(), entity.getKeyPrefix(), plainKey,
                entity.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<ApiKeyView> list(String tenantId) {
        return apiKeyRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(key -> new ApiKeyView(key.getId(), key.getName(), key.getKeyPrefix(),
                        key.getCreatedAt(), key.getLastUsedAt()))
                .toList();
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
        entity.setLastUsedAt(Instant.now());
        apiKeyRepository.save(entity);
        return Optional.of(new AuthenticatedUser(null, entity.getTenantId(), "SERVICE", true));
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
