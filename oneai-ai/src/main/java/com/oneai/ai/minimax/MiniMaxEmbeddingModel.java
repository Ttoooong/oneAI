package com.oneai.ai.minimax;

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
 * MiniMax 原生向量化实现（/v1/embeddings）。
 *
 * <p>MiniMax 与 OpenAI 的差异有两点：请求体用 {@code texts} 数组而不是 {@code input}，
 * 并且需要用 {@code type} 区分文档（db）与查询（query）。分别编码能显著提升检索命中率，
 * 因此文档入库走 {@link #embed(List)}，检索走 {@link #embedQuery(String)}。
 */
public class MiniMaxEmbeddingModel implements EmbeddingModel {

    /** 单次请求的文本条数上限，过大容易触发上游限流。 */
    private static final int BATCH_SIZE = 16;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int dimension;

    public MiniMaxEmbeddingModel(ObjectMapper objectMapper, String baseUrl, String apiKey, String model,
                                 int dimension) {
        this(objectMapper, baseUrl, apiKey, model, dimension, null, 0);
    }

    public MiniMaxEmbeddingModel(ObjectMapper objectMapper, String baseUrl, String apiKey, String model,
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
        return request(inputs, "db");
    }

    @Override
    public float[] embedQuery(String query) {
        return request(List.of(query), "query").get(0);
    }

    private List<float[]> request(List<String> inputs, String type) {
        List<float[]> result = new ArrayList<>(inputs.size());
        for (int from = 0; from < inputs.size(); from += BATCH_SIZE) {
            int to = Math.min(inputs.size(), from + BATCH_SIZE);
            result.addAll(requestBatch(inputs.subList(from, to), type));
        }
        return result;
    }

    private List<float[]> requestBatch(List<String> inputs, String type) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", model);
        body.put("type", type);
        ArrayNode texts = body.putArray("texts");
        inputs.forEach(texts::add);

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
                throw ApiException.upstream("向量模型返回异常状态：" + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode baseResp = root.path("base_resp");
            int statusCode = baseResp.path("status_code").asInt(0);
            if (statusCode != 0) {
                throw ApiException.upstream("向量模型返回错误：" + baseResp.path("status_msg").asText("未知错误"));
            }
            JsonNode vectors = root.path("vectors");
            List<float[]> result = new ArrayList<>(inputs.size());
            for (JsonNode item : vectors) {
                float[] vector = new float[item.size()];
                for (int i = 0; i < item.size(); i++) {
                    vector[i] = (float) item.get(i).asDouble();
                }
                result.add(vector);
            }
            if (result.size() != inputs.size()) {
                throw ApiException.upstream("向量模型返回数量与请求不一致");
            }
            return result;
        } catch (IOException ex) {
            throw ApiException.upstream("调用向量模型失败：" + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("调用向量模型被中断");
        }
    }
}
