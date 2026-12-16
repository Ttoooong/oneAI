package com.oneai.ai.openai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.ai.UpstreamHttpClientFactory;
import com.oneai.ai.UsageAwareChatModel;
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
 * OpenAI 兼容协议的流式对话实现（/chat/completions，stream=true）。
 */
public class OpenAiChatModel implements ChatModel, UsageAwareChatModel {

    private static final Logger log = LoggerFactory.getLogger(OpenAiChatModel.class);

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String model;

    public OpenAiChatModel(ObjectMapper objectMapper, String baseUrl, String apiKey, String model) {
        this(objectMapper, baseUrl, apiKey, model, null, 0);
    }

    public OpenAiChatModel(ObjectMapper objectMapper, String baseUrl, String apiKey, String model,
                           String proxyHost, int proxyPort) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.httpClient = UpstreamHttpClientFactory.create(proxyHost, proxyPort, Duration.ofSeconds(10));
    }

    @Override
    public String name() {
        return model;
    }

    @Override
    public void stream(List<ModelMessage> messages, Consumer<String> onDelta) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofMinutes(5))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(buildBody(messages, true).toString(),
                        StandardCharsets.UTF_8))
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
                    if ("[DONE]".equals(payload)) {
                        break;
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

    /** 非流式调用：解析上游 usage，缺失时本地估算并标记。 */
    @Override
    public Completion complete(List<ModelMessage> messages) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofMinutes(5))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(buildBody(messages, false).toString(),
                        StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                log.warn("upstream chat failed status={}", response.statusCode());
                throw ApiException.upstream("上游模型返回异常状态：" + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            String content = root.path("choices").path(0).path("message").path("content").asText("");
            JsonNode usage = root.path("usage");
            int promptTokens = usage.path("prompt_tokens").asInt(-1);
            int completionTokens = usage.path("completion_tokens").asInt(-1);
            boolean estimated = promptTokens < 0 || completionTokens < 0;
            if (estimated) {
                promptTokens = messages.stream()
                        .mapToInt(message -> TokenCounter.estimate(message.content())).sum();
                completionTokens = TokenCounter.estimate(content);
            }
            return new Completion(content, promptTokens, completionTokens, estimated);
        } catch (IOException ex) {
            throw ApiException.upstream("调用上游模型失败：" + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("调用上游模型被中断");
        }
    }

    private ObjectNode buildBody(List<ModelMessage> messages, boolean stream) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", model);
        body.put("stream", stream);
        ArrayNode array = body.putArray("messages");
        for (ModelMessage message : messages) {
            ObjectNode item = array.addObject();
            item.put("role", message.role());
            item.put("content", message.content());
        }
        return body;
    }

    private String extractDelta(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            JsonNode choices = node.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                return "";
            }
            return choices.get(0).path("delta").path("content").asText("");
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
