package com.oneai.modelgateway;

/**
 * 客户端在流式响应中主动断开。不计入上游失败，也不触发熔断。
 */
public class GatewayClientClosedException extends RuntimeException {

    public GatewayClientClosedException(Throwable cause) {
        super("客户端已断开", cause);
    }
}
