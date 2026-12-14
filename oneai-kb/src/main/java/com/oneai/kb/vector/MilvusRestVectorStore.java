package com.oneai.kb.vector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Milvus 向量库实现（RESTful v2 API，要求 Milvus 2.4+）。
 *
 * <p>集合结构：{@code id} 主键、{@code vector} 稠密向量、{@code tenant_id}/{@code kb_id}/{@code document_id}
 * 作为标量过滤字段。所有检索强制携带 {@code tenant_id} 条件。
 */
public class MilvusRestVectorStore implements VectorStore {

    private static final Logger log = LoggerFactory.getLogger(MilvusRestVectorStore.class);

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String token;
    private final String collectionName;
    private final int dimension;
    private final AtomicBoolean collectionReady = new AtomicBoolean(false);

    public MilvusRestVectorStore(ObjectMapper objectMapper, String baseUrl, String token,
                                 String collectionName, int dimension) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.token = token;
        this.collectionName = collectionName;
        this.dimension = dimension;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override
    public void upsert(List<VectorRecord> records) {
        if (records.isEmpty()) {
            return;
        }
        ensureCollection();
        ArrayNode data = objectMapper.createArrayNode();
        for (VectorRecord record : records) {
            ObjectNode item = data.addObject();
            item.put("id", record.chunkId());
            ArrayNode vector = item.putArray("vector");
            for (float value : record.vector()) {
                vector.add(value);
            }
            item.put("tenant_id", record.tenantId());
            item.put("kb_id", record.kbId());
            item.put("document_id", record.documentId());
        }
        ObjectNode body = objectMapper.createObjectNode();
        body.put("collectionName", collectionName);
        body.set("data", data);
        call("/v2/vectordb/entities/insert", body);
    }

    @Override
    public List<VectorMatch> search(String tenantId, List<String> kbIds, float[] queryVector, int topK) {
        ensureCollection();
        ObjectNode body = objectMapper.createObjectNode();
        body.put("collectionName", collectionName);
        ArrayNode data = body.putArray("data");
        ArrayNode vector = data.addArray();
        for (float value : queryVector) {
            vector.add(value);
        }
        body.put("annsField", "vector");
        body.put("limit", topK);
        ArrayNode outputFields = body.putArray("outputFields");
        outputFields.add("id");
        body.put("filter", buildFilter(tenantId, kbIds));

        JsonNode response = call("/v2/vectordb/entities/search", body);
        JsonNode hits = response.path("data");
        if (hits.isArray() && !hits.isEmpty() && hits.get(0).isArray()) {
            hits = hits.get(0);
        }
        List<VectorMatch> matches = new ArrayList<>();
        if (hits.isArray()) {
            for (JsonNode hit : hits) {
                String id = hit.path("id").asText("");
                if (id.isEmpty()) {
                    id = hit.path("entity").path("id").asText("");
                }
                double score = hit.has("distance") ? hit.get("distance").asDouble()
                        : hit.path("score").asDouble();
                matches.add(new VectorMatch(id, score));
            }
        }
        return matches;
    }

    @Override
    public void deleteByDocument(String tenantId, String documentId) {
        ensureCollection();
        ObjectNode body = objectMapper.createObjectNode();
        body.put("collectionName", collectionName);
        body.put("filter", "tenant_id == \"" + escape(tenantId) + "\" && document_id == \""
                + escape(documentId) + "\"");
        call("/v2/vectordb/entities/delete", body);
    }

    private void ensureCollection() {
        if (collectionReady.get()) {
            return;
        }
        synchronized (collectionReady) {
            if (collectionReady.get()) {
                return;
            }
            ObjectNode body = objectMapper.createObjectNode();
            body.put("collectionName", collectionName);
            ObjectNode schema = body.putObject("schema");
            schema.put("autoID", false);
            schema.put("enableDynamicField", false);
            ArrayNode fields = schema.putArray("fields");
            fields.add(field("id", "VarChar", true, 64, 0));
            fields.add(field("vector", "FloatVector", false, 0, dimension));
            fields.add(field("tenant_id", "VarChar", false, 64, 0));
            fields.add(field("kb_id", "VarChar", false, 36, 0));
            fields.add(field("document_id", "VarChar", false, 36, 0));
            ArrayNode indexParams = body.putArray("indexParams");
            ObjectNode index = indexParams.addObject();
            index.put("fieldName", "vector");
            index.put("indexName", "vector_idx");
            index.put("metricType", "COSINE");
            index.put("indexType", "AUTOINDEX");

            try {
                call("/v2/vectordb/collections/create", body);
            } catch (ApiException ex) {
                // 已存在视为成功；其他错误继续抛出。
                if (!String.valueOf(ex.getMessage()).contains("exist")) {
                    throw ex;
                }
                log.debug("milvus collection already exists: {}", collectionName);
            }
            loadCollection();
            collectionReady.set(true);
        }
    }

    /** Milvus 检索前必须把集合加载到内存；重复加载的错误直接忽略。 */
    private void loadCollection() {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("collectionName", collectionName);
        try {
            call("/v2/vectordb/collections/load", body);
        } catch (ApiException ex) {
            String message = String.valueOf(ex.getMessage());
            if (!message.contains("loaded")) {
                throw ex;
            }
            log.debug("milvus collection already loaded: {}", collectionName);
        }
    }

    private static ObjectNode field(String name, String type, boolean primary, int maxLength, int dim) {
        ObjectNode field = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        field.put("fieldName", name);
        field.put("dataType", type);
        if (primary) {
            field.put("isPrimary", true);
        }
        ObjectNode params = field.putObject("elementTypeParams");
        if (maxLength > 0) {
            params.put("max_length", maxLength);
        }
        if (dim > 0) {
            params.put("dim", dim);
        }
        return field;
    }

    private static String buildFilter(String tenantId, List<String> kbIds) {
        StringBuilder filter = new StringBuilder("tenant_id == \"").append(escape(tenantId)).append('"');
        if (kbIds != null && !kbIds.isEmpty()) {
            filter.append(" && kb_id in [");
            for (int i = 0; i < kbIds.size(); i++) {
                if (i > 0) {
                    filter.append(',');
                }
                filter.append('"').append(escape(kbIds.get(i))).append('"');
            }
            filter.append(']');
        }
        return filter.toString();
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private JsonNode call(String path, ObjectNode body) {
        if (log.isDebugEnabled()) {
            log.debug("milvus {} {}", path, body.toString());
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        if (token != null && !token.isBlank()) {
            builder.header("Authorization", "Bearer " + token);
        }
        try {
            HttpResponse<String> response =
                    httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode json = objectMapper.readTree(response.body());
            int code = json.path("code").asInt(0);
            if (response.statusCode() / 100 != 2 || code != 0) {
                String message = json.path("message").asText("milvus request failed");
                throw ApiException.upstream("Milvus 调用失败：" + message);
            }
            return json;
        } catch (IOException ex) {
            throw ApiException.upstream("Milvus 调用失败：" + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("Milvus 调用被中断");
        }
    }
}
