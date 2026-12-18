package com.oneai.modelgateway;

/**
 * 上游模型不可用：所有路由目标失败，或流式中途断开。控制器映射为 502。
 */
public class UpstreamUnavailableException extends RuntimeException {

    public UpstreamUnavailableException(String message) {
        super(message);
    }

    public UpstreamUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
