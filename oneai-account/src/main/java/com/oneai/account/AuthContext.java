package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.common.error.ErrorType;

/**
 * 当前请求的认证上下文。由 Web 层过滤器写入并在请求结束时清理。
 */
public final class AuthContext {

    private static final ThreadLocal<AuthenticatedUser> CURRENT = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void set(AuthenticatedUser user) {
        CURRENT.set(user);
    }

    public static AuthenticatedUser current() {
        AuthenticatedUser user = CURRENT.get();
        if (user == null) {
            throw new ApiException(ErrorType.UNAUTHORIZED, "未认证或登录已过期");
        }
        return user;
    }

    public static String tenantId() {
        return current().tenantId();
    }

    /** API Key 调用没有具体用户，返回 null。 */
    public static String userId() {
        return current().userId();
    }

    /**
     * 管理操作鉴权：仅租户所有者与管理员可执行。
     *
     * <p>角色以数据库中的成员记录为准，而不是 JWT 里的 role 声明 ——
     * JWT 里的角色在签发后就是陈旧的：用户被降权后，旧令牌在有效期内
     * 依然能通过检查（JWT 默认有效期 72 小时）。而且一个用户可能在多个工作空间
     * 有不同角色，单一的 role 声明本身就表达不了这种按租户区分的权限。
     */
    public static void requireAdmin() {
        AuthenticatedUser user = current();
        if (user.userId() == null || user.userId().isBlank()) {
            // 开放 API Key 调用没有具体用户，无法判定租户角色
            throw ApiException.forbidden("该操作需要用户身份，不能通过开放 API Key 执行");
        }
        MemberGuard.requireAdminFor(user.tenantId(), user.userId());
    }

    public static void clear() {
        CURRENT.remove();
    }
}
