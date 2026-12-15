package com.oneai.api.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.account.ApiKeyService;
import com.oneai.account.JwtService;
import com.oneai.api.security.AuthFilter;
import com.oneai.common.web.RequestIdFilter;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
        // /v1 为 OpenAI 兼容端点，同样需要 API Key / JWT 鉴权
        bean.addUrlPatterns("/api/*", "/v1/*");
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

    @Bean
    public WebMvcConfigurer corsConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/api/**")
                        .allowedOriginPatterns("*")
                        .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                        .allowedHeaders("*")
                        .exposedHeaders("X-Request-Id");
                registry.addMapping("/v1/**")
                        .allowedOriginPatterns("*")
                        .allowedMethods("GET", "POST", "OPTIONS")
                        .allowedHeaders("*");
            }
        };
    }
}
