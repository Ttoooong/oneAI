package com.oneai.api.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * 网关指标：按模型统计调用量、路由命中与错误，暴露在 /actuator/metrics。
 *
 * <p>命名遵循 Micrometer 约定：{@code oneai.gateway.chat}、{@code oneai.gateway.embedding}、
 * {@code oneai.gateway.errors}。
 */
@Component
public class GatewayMetrics {

    private final MeterRegistry registry;

    public GatewayMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void chat(String model, boolean routed) {
        Counter.builder("oneai.gateway.chat")
                .description("模型网关对话请求数")
                .tag("model", safe(model))
                .tag("routed", String.valueOf(routed))
                .register(registry)
                .increment();
    }

    public void embedding(String model) {
        Counter.builder("oneai.gateway.embedding")
                .description("模型网关向量化请求数")
                .tag("model", safe(model))
                .register(registry)
                .increment();
    }

    public void error(String type) {
        Counter.builder("oneai.gateway.errors")
                .description("模型网关错误数")
                .tag("type", safe(type))
                .register(registry)
                .increment();
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }
}
