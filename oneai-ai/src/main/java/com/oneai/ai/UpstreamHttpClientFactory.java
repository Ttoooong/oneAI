package com.oneai.ai;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Duration;

/**
 * 上游 HTTP 客户端工厂。
 *
 * <p>JDK 的 {@link HttpClient} 不读取 {@code HTTP_PROXY} / {@code HTTPS_PROXY} 环境变量，
 * 在需要出网代理的部署环境里会直接连接超时。因此这里支持显式指定代理，
 * 并在未指定时回退到系统属性（JVM 启动参数 {@code -Dhttp.proxyHost} 等）。
 */
public final class UpstreamHttpClientFactory {

    private UpstreamHttpClientFactory() {
    }

    /**
     * 创建客户端。{@code proxyHost} 为空表示直连（但仍会采用 JVM 的系统代理属性）。
     */
    public static HttpClient create(String proxyHost, int proxyPort, Duration connectTimeout) {
        HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(connectTimeout);
        if (proxyHost != null && !proxyHost.isBlank()) {
            builder.proxy(ProxySelector.of(new InetSocketAddress(proxyHost.trim(), proxyPort)));
        }
        return builder.build();
    }
}
