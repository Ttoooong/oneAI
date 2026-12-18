package com.oneai.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * 熔断状态机：失败率打开、打开期拒绝、半开探测恢复。
 */
class CircuitBreakerRegistryTest {

    @Test
    void 达到样本阈值且失败率过半后打开() {
        CircuitBreakerRegistry registry = new CircuitBreakerRegistry(2, 60, 1);

        assertThat(registry.allow("k")).isTrue();
        registry.recordFailure("k");
        assertThat(registry.allow("k")).isTrue();
        registry.recordFailure("k");

        assertThat(registry.state("k")).isEqualTo("OPEN");
        assertThat(registry.allow("k")).isFalse();
    }

    @Test
    void 成功会重置失败窗口() {
        CircuitBreakerRegistry registry = new CircuitBreakerRegistry(2, 60, 1);
        registry.recordFailure("k");
        registry.recordSuccess("k");
        registry.recordFailure("k");

        assertThat(registry.state("k")).isEqualTo("CLOSED");
        assertThat(registry.allow("k")).isTrue();
    }

    @Test
    void 冷却后半开放行一次探测() throws InterruptedException {
        CircuitBreakerRegistry registry = new CircuitBreakerRegistry(2, 60, 1);
        registry.recordFailure("k");
        registry.recordFailure("k");
        assertThat(registry.allow("k")).isFalse();

        Thread.sleep(1100);
        assertThat(registry.allow("k")).isTrue();
        assertThat(registry.allow("k")).isFalse();

        registry.recordSuccess("k");
        assertThat(registry.state("k")).isEqualTo("CLOSED");
        assertThat(registry.allow("k")).isTrue();
    }

    @Test
    void 半开探测失败重新打开() throws InterruptedException {
        CircuitBreakerRegistry registry = new CircuitBreakerRegistry(2, 60, 1);
        registry.recordFailure("k");
        registry.recordFailure("k");
        Thread.sleep(1100);

        assertThat(registry.allow("k")).isTrue();
        registry.recordFailure("k");

        assertThat(registry.state("k")).isEqualTo("OPEN");
        assertThat(registry.allow("k")).isFalse();
    }

    @Test
    void 中性结果释放半开探测() throws InterruptedException {
        CircuitBreakerRegistry registry = new CircuitBreakerRegistry(2, 60, 1);
        registry.recordFailure("k");
        registry.recordFailure("k");
        Thread.sleep(1100);

        assertThat(registry.allow("k")).isTrue();
        // 客户端中途断开：既不算成功也不算失败，但必须放掉探测标记
        registry.recordNeutral("k");

        assertThat(registry.allow("k")).isTrue();
    }

    @Test
    void 半开探测未回传时会在冷却周期后自行恢复() throws InterruptedException {
        CircuitBreakerRegistry registry = new CircuitBreakerRegistry(2, 60, 1);
        registry.recordFailure("k");
        registry.recordFailure("k");
        Thread.sleep(1100);

        // 探测已发出但没有任何结果回传
        assertThat(registry.allow("k")).isTrue();
        assertThat(registry.allow("k")).isFalse();

        // 超过一个冷却周期后应重新放行，而不是永久卡在半开
        Thread.sleep(1100);
        assertThat(registry.allow("k")).isTrue();
    }
}
