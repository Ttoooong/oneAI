package com.oneai.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.fake.FakeChatModel;
import com.oneai.ai.openai.OpenAiChatModel;
import com.oneai.ai.springai.SpringAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

/**
 * 按供应商协议动态构建对话模型。
 *
 * <p>业务模块只拿到 {@link ChatModel} 端口，不感知 Spring AI 类型；
 * 供应商凭据由调用方解密后传入，工厂不持有任何密钥。
 */
public class ProviderChatModelFactory {

    private final ObjectMapper objectMapper;
    private final int fakeChunkSize;

    public ProviderChatModelFactory(ObjectMapper objectMapper) {
        this(objectMapper, 8);
    }

    public ProviderChatModelFactory(ObjectMapper objectMapper, int fakeChunkSize) {
        this.objectMapper = objectMapper;
        this.fakeChunkSize = Math.max(1, fakeChunkSize);
    }

    public ChatModel create(String protocol, String baseUrl, String apiKey, String modelKey) {
        String normalized = protocol == null || protocol.isBlank()
                ? "fake" : protocol.trim().toLowerCase();
        return switch (normalized) {
            case "fake" -> new FakeChatModel(fakeChunkSize);
            case "openai", "minimax" -> new OpenAiChatModel(objectMapper,
                    requireBaseUrl(baseUrl, normalized), apiKey, modelKey);
            case "spring-ai" -> springAi(requireBaseUrl(baseUrl, normalized), apiKey, modelKey);
            default -> throw new IllegalArgumentException("不支持的模型协议：" + protocol);
        };
    }

    private ChatModel springAi(String baseUrl, String apiKey, String modelKey) {
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey == null ? "" : apiKey)
                .build();
        org.springframework.ai.chat.model.ChatModel delegate =
                org.springframework.ai.openai.OpenAiChatModel.builder()
                        .openAiApi(api)
                        .defaultOptions(OpenAiChatOptions.builder().model(modelKey).build())
                        .build();
        return new SpringAiChatModel(delegate, modelKey);
    }

    private static String requireBaseUrl(String baseUrl, String protocol) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException("协议 " + protocol + " 必须配置 baseUrl");
        }
        return baseUrl.trim();
    }
}
