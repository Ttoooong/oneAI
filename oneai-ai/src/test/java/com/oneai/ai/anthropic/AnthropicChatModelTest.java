package com.oneai.ai.anthropic;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.oneai.ai.ModelMessage;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Anthropic 协议适配测试：请求体构造（system 顶层字段、max_tokens、鉴权头）与 SSE 增量解析。
 */
class AnthropicChatModelTest {

    private HttpServer server;
    private String baseUrl;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicReference<String> receivedBody = new AtomicReference<>();
    private final AtomicReference<String> apiKeyHeader = new AtomicReference<>();
    private final AtomicReference<String> versionHeader = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            apiKeyHeader.set(exchange.getRequestHeaders().getFirst("x-api-key"));
            versionHeader.set(exchange.getRequestHeaders().getFirst("anthropic-version"));
            byte[] payload = """
                    event: message_start
                    data: {"type":"message_start","message":{"id":"1","role":"assistant"}}

                    event: ping
                    data: {"type":"ping"}

                    event: content_block_start
                    data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

                    event: content_block_delta
                    data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"你好"}}

                    event: content_block_delta
                    data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"，世界"}}

                    event: message_delta
                    data: {"type":"message_delta","delta":{"stop_reason":"end_turn"}}

                    event: message_stop
                    data: {"type":"message_stop"}

                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(payload);
            }
        });
        server.start();
        baseUrl = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void 流式增量按顺序回调且忽略非文本事件() {
        AnthropicChatModel model = new AnthropicChatModel(objectMapper, baseUrl, "test-key", "minimax-M3", 256);
        List<String> deltas = new ArrayList<>();
        model.stream(List.of(ModelMessage.user("你好")), deltas::add);

        assertThat(deltas).containsExactly("你好", "，世界");
    }

    @Test
    void system提示词提升为顶层字段且不进入messages数组() throws Exception {
        AnthropicChatModel model = new AnthropicChatModel(objectMapper, baseUrl, "test-key", "minimax-M3", 256);
        model.stream(List.of(
                ModelMessage.system("你是助手"),
                ModelMessage.user("你好")), delta -> {
        });

        JsonNode body = objectMapper.readTree(receivedBody.get());
        assertThat(body.path("system").asText()).isEqualTo("你是助手");
        assertThat(body.path("max_tokens").asInt()).isEqualTo(256);
        assertThat(body.path("model").asText()).isEqualTo("minimax-M3");
        assertThat(body.path("stream").asBoolean()).isTrue();

        JsonNode messages = body.path("messages");
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0).path("role").asText()).isEqualTo("user");
        assertThat(messages.get(0).path("content").asText()).isEqualTo("你好");
    }

    @Test
    void 鉴权使用xApiKey并携带协议版本() {
        AnthropicChatModel model = new AnthropicChatModel(objectMapper, baseUrl, "test-key", "minimax-M3", 256);
        model.stream(List.of(ModelMessage.user("你好")), delta -> {
        });

        assertThat(apiKeyHeader.get()).isEqualTo("test-key");
        assertThat(versionHeader.get()).isEqualTo("2023-06-01");
    }
}
