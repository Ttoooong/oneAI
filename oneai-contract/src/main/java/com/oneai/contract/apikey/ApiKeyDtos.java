package com.oneai.contract.apikey;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/**
 * 开放 API Key 契约。明文只在创建时返回一次。
 */
public final class ApiKeyDtos {

    public record CreateApiKeyRequest(@NotBlank @Size(max = 64) String name) {
    }

    public record ApiKeyView(String id, String name, String prefix, Instant createdAt,
                             Instant lastUsedAt) {
    }

    public record CreatedApiKeyView(String id, String name, String prefix, String plainKey,
                                    Instant createdAt) {
    }

    private ApiKeyDtos() {
    }
}
