package com.oneai.modelgateway;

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
}
