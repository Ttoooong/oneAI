package com.oneai.account;

/**
 * 已认证主体。JWT 登录用户携带 userId，API Key 调用 userId 为空。
 */
public record AuthenticatedUser(String userId, String tenantId, String role, boolean viaApiKey) {
}
