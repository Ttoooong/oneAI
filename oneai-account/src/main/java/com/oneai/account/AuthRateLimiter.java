package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.common.error.ErrorType;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 认证类接口的频率限制。
 *
 * <p>登录、注册、找回密码此前没有任何限流，攻击者可以无限次尝试密码，
 * 也会用批量注册耗尽资源。
 *
 * <p>这里用两个维度限制：
 * <ul>
 *   <li>按账号（邮箱）计数 —— 主要防线，挡住针对单个账号的撞库；</li>
 *   <li>按来源 IP 计数 —— 兜底，挡住分布式尝试与批量注册。</li>
 * </ul>
 *
 * <p>关键设计：只统计<b>失败</b>的登录。成功登录会重置计数，
 * 否则攻击者只要知道某个合法邮箱，就能把它锁死（拒绝服务）。
 */
@Component
public class AuthRateLimiter {

    /** 单账号允许的连续失败次数。 */
    private static final int DEFAULT_ACCOUNT_FAILURE_LIMIT = 5;
    /** 单账号失败计数的记忆窗口。 */
    private static final Duration ACCOUNT_WINDOW = Duration.ofMinutes(10);
    /** 单 IP 在窗口内允许的请求次数。 */
    private static final int DEFAULT_IP_REQUEST_LIMIT = 20;
    /** 单 IP 计数窗口。 */
    private static final Duration IP_WINDOW = Duration.ofMinutes(1);

    private final int accountFailureLimit;
    private final int ipRequestLimit;

    private final Map<String, Bucket> accountBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> ipBuckets = new ConcurrentHashMap<>();
    private final Map<String, Long> accountTouched = new ConcurrentHashMap<>();
    private final Map<String, Long> ipTouched = new ConcurrentHashMap<>();

    public AuthRateLimiter(
            @org.springframework.beans.factory.annotation.Value(
                    "${oneai.auth.rate-limit.account-failures:5}") int accountFailureLimit,
            @org.springframework.beans.factory.annotation.Value(
                    "${oneai.auth.rate-limit.ip-requests:20}") int ipRequestLimit) {
        this.accountFailureLimit = Math.max(1, accountFailureLimit);
        this.ipRequestLimit = Math.max(1, ipRequestLimit);
    }

    /** 默认阈值，供单元测试直接构造。 */
    public AuthRateLimiter() {
        this(DEFAULT_ACCOUNT_FAILURE_LIMIT, DEFAULT_IP_REQUEST_LIMIT);
    }

    /**
     * 检查来源 IP 的请求频率。
     *
     * @param clientIp 客户端 IP
     * @throws ApiException 超出频率时抛出 429 语义的异常
     */
    public void checkIp(String clientIp) {
        String key = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp;
        ConsumptionProbe probe = bucket(ipBuckets, ipTouched, key, ipRequestLimit, IP_WINDOW)
                .tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            throw tooManyRequests(probe);
        }
    }

    /**
     * 记录一次登录失败。超出阈值后后续请求将被拒绝。
     */
    public void recordFailure(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        String key = accountKey(email);
        bucket(accountBuckets, accountTouched, key, accountFailureLimit, ACCOUNT_WINDOW)
                .tryConsumeAndReturnRemaining(1);
    }

    /**
     * 登录成功后清空该账号的失败计数。
     */
    public void resetFailures(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        String key = accountKey(email);
        accountBuckets.remove(key);
        accountTouched.remove(key);
    }

    /**
     * 检查账号当前是否还能尝试登录。
     *
     * <p>失败次数已达上限时拒绝。通过查看桶里剩余的令牌数判断，
     * 而不是再消耗一个令牌 —— 否则检查本身也会消耗额度。
     */
    public void checkAccount(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        Bucket bucket = accountBuckets.get(accountKey(email));
        if (bucket == null) {
            return;
        }
        long remaining = bucket.getAvailableTokens();
        if (remaining <= 0) {
            throw new ApiException(ErrorType.RATE_LIMITED,
                    "登录失败次数过多，请稍后再试");
        }
    }

    private static ApiException tooManyRequests(ConsumptionProbe probe) {
        long seconds = Math.max(1, probe.getNanosToWaitForRefill() / 1_000_000_000L);
        return new ApiException(ErrorType.RATE_LIMITED,
                "尝试过于频繁，请 " + seconds + " 秒后再试");
    }

    /**
     * 取（或创建）一个限流桶，并记录最近一次使用时间。
     *
     * <p>桶本身会被回收：{@link #evictStale} 会把长时间未使用的键清掉，
     * 否则攻击者用大量不同的邮箱或 IP 就能让这两张表无限增长。
     */
    private static Bucket bucket(Map<String, Bucket> buckets, Map<String, Long> touched,
                                 String key, int capacity, Duration window) {
        touched.put(key, System.currentTimeMillis());
        return buckets.computeIfAbsent(key, ignored -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(capacity).refillGreedy(capacity, window).build())
                .build());
    }

    /**
     * 清理长时间未使用的限流记录。
     *
     * <p>限流窗口最长 10 分钟，超过这个时间没再用过的键就可以安全丢弃。
     */
    @Scheduled(fixedDelay = 300_000L, initialDelay = 300_000L)
    public void evictStale() {
        long cutoff = System.currentTimeMillis() - ACCOUNT_WINDOW.toMillis();
        accountBuckets.keySet().removeIf(key -> {
            Long last = accountTouched.get(key);
            if (last != null && last < cutoff) {
                accountTouched.remove(key);
                return true;
            }
            return false;
        });
        ipBuckets.keySet().removeIf(key -> {
            Long last = ipTouched.get(key);
            if (last != null && last < cutoff) {
                ipTouched.remove(key);
                return true;
            }
            return false;
        });
    }

    /**
     * 账号维度的键：规范化邮箱后取 SHA-256。
     *
     * <p>用哈希而不是明文，避免在内存里留存邮箱，也让大小写变体无法绕过限制。
     */
    private static String accountKey(String email) {
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(normalized.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }
}
