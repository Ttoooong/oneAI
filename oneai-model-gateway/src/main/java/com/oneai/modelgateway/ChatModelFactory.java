package com.oneai.modelgateway;

import com.oneai.ai.ChatModel;

/**
 * 模型构建端口：生产实现走 {@code ProviderChatModelFactory}，测试可注入桩实现。
 */
@FunctionalInterface
public interface ChatModelFactory {

    ChatModel create(String protocol, String baseUrl, String apiKey, String modelKey);
}
