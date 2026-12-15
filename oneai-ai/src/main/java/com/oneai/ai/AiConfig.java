package com.oneai.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.agent.ReActEngine;
import com.oneai.ai.fake.FakeChatModel;
import com.oneai.ai.fake.FakeEmbeddingModel;
import com.oneai.ai.minimax.MiniMaxEmbeddingModel;
import com.oneai.ai.openai.OpenAiChatModel;
import com.oneai.ai.openai.OpenAiEmbeddingModel;
import com.oneai.ai.springai.SpringAiChatModel;
import com.oneai.ai.springai.SpringAiEmbeddingModel;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 模型装配。{@code oneai.ai.provider=fake|openai|minimax|spring-ai}，默认 fake，保证本地与 CI 不依赖外网。
 *
 * <p>{@code spring-ai} 复用 {@code oneai.ai.openai.*} 配置（OpenAI 兼容端点），
 * 但底层换成 Spring AI 的 ChatModel / EmbeddingModel，用于验证适配层与工具调用能力。
 */
@Configuration
public class AiConfig {

    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "fake", matchIfMissing = true)
    public ChatModel fakeChatModel(@Value("${oneai.ai.fake.chunk-size:8}") int chunkSize) {
        return new FakeChatModel(chunkSize);
    }

    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "fake", matchIfMissing = true)
    public EmbeddingModel fakeEmbeddingModel(@Value("${oneai.ai.fake.dimension:64}") int dimension) {
        return new FakeEmbeddingModel(dimension);
    }

    /** 按供应商协议动态构建模型，供模型网关路由使用。 */
    @Bean
    public ProviderChatModelFactory providerChatModelFactory(
            ObjectMapper objectMapper,
            @Value("${oneai.ai.fake.chunk-size:8}") int chunkSize) {
        return new ProviderChatModelFactory(objectMapper, chunkSize);
    }

    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "openai")
    public ChatModel openAiChatModel(
            ObjectMapper objectMapper,
            @Value("${oneai.ai.openai.base-url}") String baseUrl,
            @Value("${oneai.ai.openai.api-key}") String apiKey,
            @Value("${oneai.ai.openai.chat-model}") String model) {
        return new OpenAiChatModel(objectMapper, baseUrl, apiKey, model);
    }

    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "openai")
    public EmbeddingModel openAiEmbeddingModel(
            ObjectMapper objectMapper,
            @Value("${oneai.ai.openai.base-url}") String baseUrl,
            @Value("${oneai.ai.openai.api-key}") String apiKey,
            @Value("${oneai.ai.openai.embedding-model}") String model,
            @Value("${oneai.ai.openai.embedding-dim:1536}") int dimension) {
        return new OpenAiEmbeddingModel(objectMapper, baseUrl, apiKey, model, dimension);
    }

    /** MiniMax：对话走 OpenAI 兼容协议，向量走原生 texts/type 协议。 */
    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "minimax")
    public ChatModel miniMaxChatModel(
            ObjectMapper objectMapper,
            @Value("${oneai.ai.minimax.base-url}") String baseUrl,
            @Value("${oneai.ai.minimax.api-key}") String apiKey,
            @Value("${oneai.ai.minimax.chat-model}") String model) {
        return new OpenAiChatModel(objectMapper, baseUrl, apiKey, model);
    }

    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "minimax")
    public EmbeddingModel miniMaxEmbeddingModel(
            ObjectMapper objectMapper,
            @Value("${oneai.ai.minimax.base-url}") String baseUrl,
            @Value("${oneai.ai.minimax.api-key}") String apiKey,
            @Value("${oneai.ai.minimax.embedding-model}") String model,
            @Value("${oneai.ai.minimax.embedding-dim:1536}") int dimension) {
        return new MiniMaxEmbeddingModel(objectMapper, baseUrl, apiKey, model, dimension);
    }

    /** Spring AI 底层模型，供对话端口与 ReAct 运行时共享。 */
    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "spring-ai")
    public org.springframework.ai.chat.model.ChatModel springAiDelegateChatModel(
            @Value("${oneai.ai.openai.base-url}") String baseUrl,
            @Value("${oneai.ai.openai.api-key}") String apiKey,
            @Value("${oneai.ai.openai.chat-model}") String model) {
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .build();
        OpenAiChatOptions options = OpenAiChatOptions.builder().model(model).build();
        return org.springframework.ai.openai.OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(options)
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "spring-ai")
    public ChatModel springAiChatModel(
            @Qualifier("springAiDelegateChatModel") org.springframework.ai.chat.model.ChatModel delegate,
            @Value("${oneai.ai.openai.chat-model}") String model) {
        return new SpringAiChatModel(delegate, model);
    }

    /** ReAct 运行时：仅在 Spring AI 提供方下可用，fake 提供方继续走旧的单轮对话。 */
    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "spring-ai")
    public ReActEngine reActEngine(
            @Qualifier("springAiDelegateChatModel") org.springframework.ai.chat.model.ChatModel delegate,
            ObjectMapper objectMapper) {
        return new ReActEngine(delegate, objectMapper);
    }

    /** Spring AI 适配的向量模型，复用 OpenAI 兼容端点配置。 */
    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "spring-ai")
    public EmbeddingModel springAiEmbeddingModel(
            @Value("${oneai.ai.openai.base-url}") String baseUrl,
            @Value("${oneai.ai.openai.api-key}") String apiKey,
            @Value("${oneai.ai.openai.embedding-model}") String model,
            @Value("${oneai.ai.openai.embedding-dim:1536}") int dimension) {
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .build();
        OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder()
                .model(model)
                .dimensions(dimension)
                .build();
        org.springframework.ai.embedding.EmbeddingModel delegate =
                new org.springframework.ai.openai.OpenAiEmbeddingModel(api, MetadataMode.EMBED, options);
        return new SpringAiEmbeddingModel(delegate, model, dimension);
    }
}
