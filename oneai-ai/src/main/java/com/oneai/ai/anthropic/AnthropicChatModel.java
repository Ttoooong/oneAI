package com.oneai.ai.anthropic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.UpstreamHttpClientFactory;
import com.oneai.common.error.ApiException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Anthropic Messages 协议（{@code /v1/messages}）的流式对话实现。
 *
 * <p>与 OpenAI 协议的差异：
 * <ul>
 *   <li>system 提示词是顶层字段，不放在 messages 数组里；</li>
 *   <li>必须传 {@code max_tokens}；</li>
 *   <li>鉴权用 {@code x-api-key}（同时兼容 {@code Authorization: Bearer}）；</li>
 *   <li>流式增量为 {@code content_block_delta} 事件里的 {@code delta.text}，
 *       而不是 OpenAI 的 {@code choices[0].delta.content}。</li>
 * </ul>
 */
public class AnthropicChatModel implements ChatModel {

    private static final Logger log = LoggerFactory.getLogger(AnthropicChatModel.class);

    private static final int DEFAULT_MAX_TOKENS = 4096;
    private static final String ANTHROPIC_VERSION = "2023-06-01";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int maxTokens;

    public AnthropicChatModel(ObjectMapper objectMapper, String baseUrl, String apiKey, String model,
                              int maxTokens) {
        this(objectMapper, baseUrl, apiKey, model, maxTokens, null, 0);
    }

    public AnthropicChatModel(ObjectMapper objectMapper, String baseUrl, String apiKey, String model,
                              int maxTokens, String proxyHost, int proxyPort) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.maxTokens = maxTokens;
        this.httpClient = UpstreamHttpClientFactory.create(proxyHost, proxyPort, Duration.ofSeconds(10));
    }

    @Override
    public String name() {
        return model;
    }

    @Override
    public void stream(List<ModelMessage> messages, Consumer<String> onDelta) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", model);
        body.put("max_tokens", maxTokens);
        body.put("stream", true);

        ArrayNode array = body.putArray("messages");
        for (ModelMessage message : messages) {
            // system 角色是 Anthropic 的顶层字段，不能作为 message 出现
            if ("system".equals(message.role())) {
                continue;
            }
            ObjectNode item = array.addObject();
            item.put("role", "assistant".equals(message.role()) ? "assistant" : "user");
            item.put("content", message.content());
        }
        String systemPrompt = messages.stream()
                .filter(message -> "system".equals(message.role()))
                .map(ModelMessage::content)
                .filter(content -> content != null && !content.isBlank())
                .reduce((left, right) -> left + "\n\n" + right)
                .orElse(null);
        if (systemPrompt != null) {
            body.put("system", systemPrompt);
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/messages"))
                .timeout(Duration.ofMinutes(5))
                .header("Content-Type", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", ANTHROPIC_VERSION)
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();

        try {
            HttpResponse<InputStream> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() / 100 != 2) {
                String detail = readLimited(response.body());
                log.warn("upstream chat failed status={} body={}", response.statusCode(), detail);
                throw ApiException.upstream("上游模型返回异常状态：" + response.statusCode());
            }
            try (BufferedReader reader =
                         new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.startsWith("data:")) {
                        continue;
                    }
                    String payload = line.substring(5).trim();
                    if (payload.isEmpty()) {
                        continue;
                    }
                    String delta = extractDelta(payload);
                    if (!delta.isEmpty()) {
                        onDelta.accept(delta);
                    }
                }
            }
        } catch (IOException ex) {
            throw ApiException.upstream("调用上游模型失败：" + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("调用上游模型被中断");
        }
    }

    /**
     * 提取增量文本。只关心 {@code content_block_delta} 事件；
     * {@code message_start} / {@code ping} / {@code message_delta} 等事件忽略。
     */
    private String extractDelta(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            if (!"content_block_delta".equals(node.path("type").asText(""))) {
                return "";
            }
            JsonNode delta = node.path("delta");
            // text_delta 携带文本；thinking_delta 是推理内容，不作为回答输出
            if (!"text_delta".equals(delta.path("type").asText(""))) {
                return "";
            }
            return delta.path("text").asText("");
        } catch (IOException ex) {
            log.debug("skip malformed stream chunk: {}", payload);
            return "";
        }
    }

    private static String readLimited(InputStream inputStream) {
        try (InputStream in = inputStream) {
            byte[] bytes = in.readNBytes(2048);
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "";
        }
    }
}
