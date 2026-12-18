package com.oneai.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneai.common.error.ApiException;
import org.junit.jupiter.api.Test;

/**
 * 认证接口的频率限制。
 */
class AuthRateLimiterTest {

    @Test
    void 连续失败超过阈值后被拒绝() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("user@example.com");
        }
        assertThatThrownBy(() -> limiter.checkAccount("user@example.com"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void 登录成功后清除失败计数() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("user@example.com");
        }
        limiter.resetFailures("user@example.com");
        // 不应抛异常
        limiter.checkAccount("user@example.com");
    }

    @Test
    void 邮箱大小写变体无法绕过限制() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("user@example.com");
        }
        assertThatThrownBy(() -> limiter.checkAccount("USER@EXAMPLE.COM"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void 不同账号互不影响() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("a@example.com");
        }
        limiter.checkAccount("b@example.com");
    }

    @Test
    void 同一IP请求过多被拒绝() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 20; i++) {
            limiter.checkIp("10.0.0.1");
        }
        assertThatThrownBy(() -> limiter.checkIp("10.0.0.1"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void 不同IP互不影响() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 20; i++) {
            limiter.checkIp("10.0.0.1");
        }
        limiter.checkIp("10.0.0.2");
    }

    @Test
    void 清理会回收长期未使用的记录() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 30; i++) {
            limiter.checkIp("10.0.0." + i);
            limiter.recordFailure("user" + i + "@example.com");
        }
        limiter.evictStale();
        // 清理后不应抛异常，且仍能继续使用
        limiter.checkIp("10.0.0.1");
    }
}
