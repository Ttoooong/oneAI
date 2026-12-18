package com.oneai.gateway;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 轻量熔断器：按「供应商 + 模型」统计滑动窗口失败率。
 *
 * <p>窗口内样本达到阈值且失败率超过 50% 时打开，打开期间直接跳过该目标；
 * 冷却结束后放行一次半开探测：成功关闭，失败重新打开。单机内存实现，语义与后续 Redis 版一致。
 */
@Component
public class CircuitBreakerRegistry {

    private final int minSamples;
    private final long windowNanos;
    private final long openNanos;
    private final Map<String, Breaker> breakers = new ConcurrentHashMap<>();

    public CircuitBreakerRegistry(
            @Value("${oneai.gateway.circuit.min-samples:5}") int minSamples,
            @Value("${oneai.gateway.circuit.window-seconds:60}") int windowSeconds,
            @Value("${oneai.gateway.circuit.open-seconds:30}") int openSeconds) {
        this.minSamples = Math.max(2, minSamples);
        this.windowNanos = TimeUnit.SECONDS.toNanos(Math.max(1, windowSeconds));
        this.openNanos = TimeUnit.SECONDS.toNanos(Math.max(1, openSeconds));
    }

    /** 是否允许调用：熔断打开时返回 false；半开状态只放行一个探测。 */
    public boolean allow(String key) {
        return breakers.computeIfAbsent(key, ignored -> new Breaker()).allow();
    }

    public void recordSuccess(String key) {
        breakers.computeIfAbsent(key, ignored -> new Breaker()).success();
    }

    public void recordFailure(String key) {
        breakers.computeIfAbsent(key, ignored -> new Breaker()).failure();
    }

    /**
     * 记录一次「与上游健康度无关」的结果（例如客户端主动断开）。
     *
     * <p>只清掉半开探测标记，不计入失败率：客户端断开不代表上游有问题，
     * 但如果不清掉，半开探测会一直占着不放，该目标将永久不可用。
     */
    public void recordNeutral(String key) {
        breakers.computeIfAbsent(key, ignored -> new Breaker()).neutral();
    }

    /** 供管理接口与测试观察状态。 */
    public String state(String key) {
        Breaker breaker = breakers.get(key);
        return breaker == null ? "CLOSED" : breaker.state();
    }

    private final class Breaker {

        private final Deque<Long> failures = new ArrayDeque<>();
        private final Deque<Long> successes = new ArrayDeque<>();
        private long openUntil;
        private boolean probing;
        private long probeStartedNanos;

        synchronized boolean allow() {
            long now = System.nanoTime();
            if (openUntil == 0) {
                return true;
            }
            if (now < openUntil) {
                return false;
            }
            if (probing) {
                // 探测已经发出但没有任何结果回传（例如客户端中途断开）。
                // 超过一个冷却周期仍未回传就放弃这次探测，避免目标被永久卡在半开。
                if (now - probeStartedNanos < openNanos) {
                    return false;
                }
                probing = false;
            }
            probing = true;
            probeStartedNanos = now;
            return true;
        }

        synchronized void success() {
            failures.clear();
            successes.clear();
            openUntil = 0;
            probing = false;
            successes.addLast(System.nanoTime());
        }

        /** 中性结果：不计入失败率，但释放半开探测标记。 */
        synchronized void neutral() {
            probing = false;
        }

        synchronized void failure() {
            long now = System.nanoTime();
            if (probing || openUntil > 0) {
                openUntil = now + openNanos;
                probing = false;
                return;
            }
            failures.addLast(now);
            prune(now);
            int total = failures.size() + successes.size();
            if (failures.size() >= minSamples && failures.size() * 2 >= total) {
                openUntil = now + openNanos;
            }
        }

        synchronized String state() {
            long now = System.nanoTime();
            if (openUntil == 0) {
                return "CLOSED";
            }
            return now < openUntil ? "OPEN" : "HALF_OPEN";
        }

        private void prune(long now) {
            pruneQueue(failures, now);
            pruneQueue(successes, now);
        }

        private void pruneQueue(Deque<Long> queue, long now) {
            while (!queue.isEmpty() && now - queue.peekFirst() > windowNanos) {
                queue.removeFirst();
            }
        }
    }
}
