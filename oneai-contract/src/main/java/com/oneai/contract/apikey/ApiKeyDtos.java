package com.oneai.contract.apikey;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * 开放 API Key 契约。明文只在创建时返回一次。
 */
public final class ApiKeyDtos {

    /** scopes 可选 chat / kb / studio / admin，留空表示不限制。 */
    public record CreateApiKeyRequest(
            @NotBlank @Size(max = 64) String name,
            List<String> scopes,
            Instant expiresAt) {
    }

    public record ApiKeyView(
            String id,
            String name,
            String prefix,
            List<String> scopes,
            Instant expiresAt,
            boolean enabled,
            Instant createdAt,
            Instant lastUsedAt) {
    }

    public record CreatedApiKeyView(
            String id,
            String name,
            String prefix,
            String plainKey,
            List<String> scopes,
            Instant expiresAt,
            Instant createdAt) {
    }

    private ApiKeyDtos() {
    }
}
