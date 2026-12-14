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

    public static void clear() {
        CURRENT.remove();
    }
}
