package com.oneai.api.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.account.ApiKeyService;
import com.oneai.account.JwtService;
import com.oneai.api.security.AuthFilter;
import com.oneai.common.web.RequestIdFilter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层装配：请求追踪、认证过滤、SSE 线程池、跨域。
 */
@Configuration
public class WebConfig {

    @Bean
    public FilterRegistrationBean<RequestIdFilter> requestIdFilter() {
        FilterRegistrationBean<RequestIdFilter> bean = new FilterRegistrationBean<>(new RequestIdFilter());
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        bean.addUrlPatterns("/*");
        return bean;
    }

    @Bean
    public FilterRegistrationBean<AuthFilter> authFilter(JwtService jwtService,
                                                         ApiKeyService apiKeyService,
                                                         ObjectMapper objectMapper) {
        FilterRegistrationBean<AuthFilter> bean = new FilterRegistrationBean<>(
                new AuthFilter(jwtService, apiKeyService, objectMapper));
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        // /v1/* 是 OpenAI 兼容网关，自行校验 oai_ 开放 Key 并返回标准 OpenAI 错误结构
        bean.addUrlPatterns("/api/*");
        return bean;
    }

    /**
     * SSE 流式任务线程池。与 Web 容器线程解耦，避免长连接占满请求线程。
     */
    @Bean(name = "chatStreamExecutor")
    public Executor chatStreamExecutor() {
        AtomicInteger counter = new AtomicInteger();
        return new ThreadPoolExecutor(4, 16, 60, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(200),
                runnable -> {
                    Thread thread = new Thread(runnable, "chat-stream-" + counter.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
    }

    /**
     * 跨域配置。
     *
     * <p>只允许平台自己的前端来源。之前用 {@code allowedOriginPatterns("*")}，
     * 任何站点都能带上 Authorization 头调用接口；虽然读不到响应，
     * 但仍会放大未授权访问面。
     */
    @Bean
    public WebMvcConfigurer corsConfigurer(
            @Value("${oneai.web.base-url:http://localhost:5173}") String baseUrl,
            @Value("${oneai.web.allowed-origins:}") String extraOrigins) {
        List<String> origins = new ArrayList<>();
        addOrigin(origins, baseUrl);
        for (String origin : extraOrigins.split(",")) {
            addOrigin(origins, origin);
        }
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                if (origins.isEmpty()) {
                    return;
                }
                registry.addMapping("/api/**")
                        .allowedOrigins(origins.toArray(new String[0]))
                        .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                        .allowedHeaders("Authorization", "Content-Type", "X-Request-Id")
                        .exposedHeaders("X-Request-Id")
                        .allowCredentials(false)
                        .maxAge(3600);
            }
        };
    }

    /** 收集合法来源；忽略空值与通配符。 */
    private static void addOrigin(List<String> origins, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        for (String origin : value.split(",")) {
            String trimmed = origin.strip();
            if (trimmed.isEmpty() || "*".equals(trimmed)) {
                continue;
            }
            if (!origins.contains(trimmed)) {
                origins.add(trimmed);
            }
        }
    }
}
