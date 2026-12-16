package com.oneai.ai.openai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.oneai.ai.EmbeddingModel;
import com.oneai.ai.UpstreamHttpClientFactory;
import com.oneai.common.error.ApiException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenAI 兼容协议的向量化实现（/embeddings）。
 */
public class OpenAiEmbeddingModel implements EmbeddingModel {

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int dimension;

    public OpenAiEmbeddingModel(ObjectMapper objectMapper, String baseUrl, String apiKey, String model,
                                int dimension) {
        this(objectMapper, baseUrl, apiKey, model, dimension, null, 0);
    }

    public OpenAiEmbeddingModel(ObjectMapper objectMapper, String baseUrl, String apiKey, String model,
                                int dimension, String proxyHost, int proxyPort) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.dimension = dimension;
        this.httpClient = UpstreamHttpClientFactory.create(proxyHost, proxyPort, Duration.ofSeconds(10));
    }

    @Override
    public String name() {
        return model;
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
    public List<float[]> embed(List<String> inputs) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", model);
        ArrayNode array = body.putArray("input");
        inputs.forEach(array::add);

        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/embeddings"))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();

        try {
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                throw ApiException.upstream("上游向量模型返回异常状态：" + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.path("data");
            List<float[]> result = new ArrayList<>(inputs.size());
            for (JsonNode item : data) {
                JsonNode embedding = item.path("embedding");
                float[] vector = new float[embedding.size()];
                for (int i = 0; i < embedding.size(); i++) {
                    vector[i] = (float) embedding.get(i).asDouble();
                }
                result.add(vector);
            }
            if (result.size() != inputs.size()) {
                throw ApiException.upstream("上游向量模型返回数量与请求不一致");
            }
            return result;
        } catch (IOException ex) {
            throw ApiException.upstream("调用上游向量模型失败：" + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("调用上游向量模型被中断");
        }
    }
}
