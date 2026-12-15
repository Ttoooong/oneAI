package com.oneai.api.security;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 模型网关限流器：按租户维度做令牌桶。
 *
 * <p>当前是进程内实现，够单机与测试使用；M2 后续会换成 Redis 实现以支持多实例，
 * 但语义保持一致：桶容量 = 每分钟请求数，按秒匀速补充。
 */
@Component
public class GatewayRateLimiter {

    private final double permitsPerSecond;
    private final double burst;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public GatewayRateLimiter(
            @Value("${oneai.gateway.rate-limit.requests-per-minute:120}") int requestsPerMinute) {
        int rpm = Math.max(1, requestsPerMinute);
        this.permitsPerSecond = rpm / 60.0;
        this.burst = rpm;
    }

    /** 返回 false 表示本次请求应被拒绝（429）。 */
    public boolean tryAcquire(String key) {
        return windows.computeIfAbsent(key, ignored -> new Window(burst))
                .tryAcquire(permitsPerSecond, burst);
    }

    /** 令牌桶：允许突发到容量上限，之后按速率补充。 */
    private static final class Window {

        private double tokens;
        private long lastNanos;

        private Window(double capacity) {
            this.tokens = capacity;
            this.lastNanos = System.nanoTime();
        }

        private synchronized boolean tryAcquire(double rate, double capacity) {
            long now = System.nanoTime();
            double elapsed = (now - lastNanos) / 1_000_000_000.0;
            lastNanos = now;
            tokens = Math.min(capacity, tokens + elapsed * rate);
            if (tokens >= 1.0) {
                tokens -= 1.0;
                return true;
            }
            return false;
        }
    }
}
