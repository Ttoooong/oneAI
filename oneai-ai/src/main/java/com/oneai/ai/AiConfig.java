package com.oneai.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.anthropic.AnthropicChatModel;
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
 * 模型装配。{@code oneai.ai.provider=fake|openai|minimax|anthropic}，默认 fake，
 * 保证本地与 CI 不依赖外网。
 *
 * <p>所有走外网的 provider 都支持 {@code oneai.ai.proxy.*} 指定的出网代理；
 * JDK 的 HttpClient 不认 HTTP_PROXY 环境变量，需要在这里显式传入。
 */
@Configuration
public class AiConfig {

    private static final String PROXY_HOST = "${oneai.ai.proxy.host:}";
    private static final String PROXY_PORT = "${oneai.ai.proxy.port:0}";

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
            @Value("${oneai.ai.openai.chat-model}") String model,
            @Value(PROXY_HOST) String proxyHost,
            @Value(PROXY_PORT) int proxyPort) {
        return new OpenAiChatModel(objectMapper, baseUrl, apiKey, model, proxyHost, proxyPort);
    }

    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "openai")
    public EmbeddingModel openAiEmbeddingModel(
            ObjectMapper objectMapper,
            @Value("${oneai.ai.openai.base-url}") String baseUrl,
            @Value("${oneai.ai.openai.api-key}") String apiKey,
            @Value("${oneai.ai.openai.embedding-model}") String model,
            @Value("${oneai.ai.openai.embedding-dim:1536}") int dimension,
            @Value(PROXY_HOST) String proxyHost,
            @Value(PROXY_PORT) int proxyPort) {
        return new OpenAiEmbeddingModel(objectMapper, baseUrl, apiKey, model, dimension,
                proxyHost, proxyPort);
    }

    /** MiniMax：对话走 OpenAI 兼容协议，向量走原生 texts/type 协议。 */
    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "minimax")
    public ChatModel miniMaxChatModel(
            ObjectMapper objectMapper,
            @Value("${oneai.ai.minimax.base-url}") String baseUrl,
            @Value("${oneai.ai.minimax.api-key}") String apiKey,
            @Value("${oneai.ai.minimax.chat-model}") String model,
            @Value(PROXY_HOST) String proxyHost,
            @Value(PROXY_PORT) int proxyPort) {
        return new OpenAiChatModel(objectMapper, baseUrl, apiKey, model, proxyHost, proxyPort);
    }

    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "minimax")
    public EmbeddingModel miniMaxEmbeddingModel(
            ObjectMapper objectMapper,
            @Value("${oneai.ai.minimax.base-url}") String baseUrl,
            @Value("${oneai.ai.minimax.api-key}") String apiKey,
            @Value("${oneai.ai.minimax.embedding-model}") String model,
            @Value("${oneai.ai.minimax.embedding-dim:1536}") int dimension,
            @Value(PROXY_HOST) String proxyHost,
            @Value(PROXY_PORT) int proxyPort) {
        return new MiniMaxEmbeddingModel(objectMapper, baseUrl, apiKey, model, dimension,
                proxyHost, proxyPort);
    }

    /**
     * Anthropic 兼容协议：对话走 {@code /v1/messages}，
     * 向量仍走 MiniMax 原生的 {@code /v1/embeddings}（该协议没有 Anthropic 变体）。
     */
    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "anthropic")
    public ChatModel anthropicChatModel(
            ObjectMapper objectMapper,
            @Value("${oneai.ai.anthropic.base-url}") String baseUrl,
            @Value("${oneai.ai.anthropic.api-key}") String apiKey,
            @Value("${oneai.ai.anthropic.chat-model}") String model,
            @Value("${oneai.ai.anthropic.max-tokens:4096}") int maxTokens,
            @Value(PROXY_HOST) String proxyHost,
            @Value(PROXY_PORT) int proxyPort) {
        return new AnthropicChatModel(objectMapper, baseUrl, apiKey, model, maxTokens,
                proxyHost, proxyPort);
    }

    @Bean
    @ConditionalOnProperty(name = "oneai.ai.provider", havingValue = "anthropic")
    public EmbeddingModel anthropicEmbeddingModel(
            ObjectMapper objectMapper,
            @Value("${oneai.ai.anthropic.embedding-base-url:${oneai.ai.minimax.base-url:https://api.minimax.cn/v1}}")
            String baseUrl,
            @Value("${oneai.ai.anthropic.api-key}") String apiKey,
            @Value("${oneai.ai.anthropic.embedding-model:embo-01}") String model,
            @Value("${oneai.ai.anthropic.embedding-dim:1536}") int dimension,
            @Value(PROXY_HOST) String proxyHost,
            @Value(PROXY_PORT) int proxyPort) {
        return new MiniMaxEmbeddingModel(objectMapper, baseUrl, apiKey, model, dimension,
                proxyHost, proxyPort);
    }
}
