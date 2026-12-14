package com.oneai.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.fake.FakeChatModel;
import com.oneai.ai.fake.FakeEmbeddingModel;
import com.oneai.ai.minimax.MiniMaxEmbeddingModel;
import com.oneai.ai.openai.OpenAiChatModel;
import com.oneai.ai.openai.OpenAiEmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 模型装配。{@code oneai.ai.provider=fake|openai}，默认 fake，保证本地与 CI 不依赖外网。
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
}
