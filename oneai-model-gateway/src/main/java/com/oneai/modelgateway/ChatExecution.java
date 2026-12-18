package com.oneai.modelgateway;

/**
 * 一次网关调用的结果：实际承接的模型、来源与文本内容。
 *
 * <p>{@code estimatedUsage=true} 表示 token 由本地估算（上游未返回 usage）。
 */
public record ChatExecution(String routeAlias, String model, String providerId,
                            String modelDefinitionId, String content,
                            int promptTokens, int completionTokens, boolean estimatedUsage) {

    public boolean routed() {
        return routeAlias != null;
    }
}
