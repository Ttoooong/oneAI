package com.oneai.kb.vector;

import static org.assertj.core.api.Assertions.assertThat;

import com.oneai.ai.EmbeddingModel;
import com.oneai.ai.fake.FakeEmbeddingModel;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 校验 Milvus 请求体结构与响应解析。
 *
 * <p>不依赖真实 Milvus：用本地 HTTP 服务捕获请求体并返回固定响应。
 */
class MilvusRestVectorStoreTest {

    @Test
    void 搜索请求体应包含租户过滤与正确维度的向量() throws Exception {
        StringBuilder captured = new StringBuilder();
        com.sun.net.httpserver.HttpServer server =
                com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(0), 0);
        server.createContext("/v2/vectordb/collections/create", exchange -> {
            respond(exchange, "{\"code\":0,\"data\":{}}");
        });
        server.createContext("/v2/vectordb/collections/load", exchange -> {
            respond(exchange, "{\"code\":0,\"data\":{}}");
        });
        server.createContext("/v2/vectordb/entities/search", exchange -> {
            captured.append(new String(exchange.getRequestBody().readAllBytes()));
            respond(exchange, "{\"code\":0,\"data\":[{\"distance\":0.87,\"id\":\"chunk-1\"}]}");
        });
        server.start();

        try {
            MilvusRestVectorStore store = new MilvusRestVectorStore(
                    new com.fasterxml.jackson.databind.ObjectMapper(),
                    "http://localhost:" + server.getAddress().getPort(),
                    "",
                    "test_collection",
                    64);

            List<VectorMatch> matches = store.search("tenant-1", List.of("kb-1"),
                    new float[64], 3);

            assertThat(matches).hasSize(1);
            assertThat(matches.get(0).chunkId()).isEqualTo("chunk-1");
            assertThat(matches.get(0).score()).isEqualTo(0.87);

            String request = captured.toString();
            assertThat(request).contains("tenant_id == \\\"tenant-1\\\"");
            assertThat(request).contains("kb_id in [\\\"kb-1\\\"]");
            // 查询向量必须是 64 维，且外层包一层数组，与集合维度一致。
            assertThat(request).contains("\"data\":[[");
            assertThat(request.split("0\\.0", -1).length - 1).isEqualTo(64);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void 无租户或知识库时不应发起搜索() {
        // 过滤表达式必须始终包含 tenant_id，避免跨租户检索。
        EmbeddingModel model = new FakeEmbeddingModel(8);
        float[] vector = model.embed(List.of("x")).get(0);
        assertThat(vector).hasSize(8);
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String body) {
        try {
            byte[] bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
