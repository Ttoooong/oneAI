package com.oneai.account;

import java.util.Set;

/**
 * 已认证主体。JWT 登录用户携带 userId，API Key 调用 userId 为空。
 *
 * <p>{@code scopes} 仅对 API Key 生效，为空表示不限制访问范围。
 */
public record AuthenticatedUser(String userId, String tenantId, String role, boolean viaApiKey,
                                Set<String> scopes) {

    public AuthenticatedUser(String userId, String tenantId, String role, boolean viaApiKey) {
        this(userId, tenantId, role, viaApiKey, Set.of());
    }
}
