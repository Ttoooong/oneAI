package com.oneai.studio;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.StudioDtos.McpToolView;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MCP 客户端：基于 JSON-RPC 2.0 over HTTP 的最小实现。
 *
 * <p>只覆盖 oneAI 需要的三个方法：{@code initialize}、{@code tools/list}、{@code tools/call}。
 * 服务端若返回单条 JSON 或 SSE 帧（{@code data: ...}）都能解析；{@code initialize} 失败不阻断，
 * 以便对接不要求握手的简化实现。
 */
public class McpClient {

    private static final String PROTOCOL_VERSION = "2024-11-05";

    /**
     * 共享的 HTTP 客户端。
     *
     * <p>{@code HttpClient} 自带选择器线程与连接池，每次调用都新建一个会造成
     * 线程与连接反复创建销毁，TLS 握手也无法复用。
     */
    private static final HttpClient SHARED_HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String endpoint;
    private final Map<String, String> headers;
    private final AtomicInteger ids = new AtomicInteger();
    private volatile String sessionId;

    public McpClient(ObjectMapper objectMapper, String endpoint, Map<String, String> headers) {
        this.objectMapper = objectMapper;
        this.endpoint = endpoint;
        this.headers = headers == null ? Map.of() : headers;
        this.httpClient = SHARED_HTTP_CLIENT;
    }

    public List<McpToolView> listTools() {
        JsonNode result = request("tools/list", Map.of());
        JsonNode tools = result.path("tools");
        List<McpToolView> views = new ArrayList<>();
        if (tools.isArray()) {
            for (JsonNode tool : tools) {
                views.add(new McpToolView(
                        tool.path("name").asText(""),
                        tool.path("description").asText(""),
                        toMap(tool.path("inputSchema"))));
            }
        }
        return views;
    }

    public String callTool(String name, Map<String, Object> arguments) {
        JsonNode result = request("tools/call", Map.of(
                "name", name,
                "arguments", arguments == null ? Map.of() : arguments));
        JsonNode content = result.path("content");
        StringBuilder text = new StringBuilder();
        if (content.isArray()) {
            for (JsonNode item : content) {
                if ("text".equals(item.path("type").asText())) {
                    if (!text.isEmpty()) {
                        text.append('\n');
                    }
                    text.append(item.path("text").asText(""));
                }
            }
        }
        if (text.isEmpty()) {
            text.append(result.toString());
        }
        if (result.path("isError").asBoolean(false)) {
            throw ApiException.upstream("MCP 工具返回错误：" + text);
        }
        return text.toString();
    }

    private JsonNode request(String method, Object params) {
        try {
            return doRequest(method, params, true);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.upstream("MCP 调用失败（" + method + "）：" + ex.getMessage());
        }
    }

    private JsonNode doRequest(String method, Object params, boolean allowInitialize) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("jsonrpc", "2.0");
        payload.put("id", ids.incrementAndGet());
        payload.put("method", method);
        payload.put("params", params);

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(
                        objectMapper.writeValueAsString(payload), StandardCharsets.UTF_8));
        headers.forEach(builder::header);
        if (sessionId != null && !sessionId.isBlank()) {
            builder.header("Mcp-Session-Id", sessionId);
        }

        HttpResponse<String> response = httpClient.send(builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        response.headers().firstValue("Mcp-Session-Id").ifPresent(value -> sessionId = value);

        if (response.statusCode() / 100 != 2) {
            throw ApiException.upstream("MCP 服务返回 HTTP " + response.statusCode()
                    + "：" + truncate(response.body()));
        }
        JsonNode json = parse(response.body());

        if (allowInitialize && json.has("error") && json.path("error").path("message").asText("")
                .toLowerCase().contains("initialize")) {
            initialize();
            return doRequest(method, params, false);
        }
        if (json.has("error")) {
            throw ApiException.upstream("MCP 返回错误：" + json.path("error").path("message").asText("未知错误"));
        }
        return json.path("result");
    }

    private void initialize() {
        try {
            Map<String, Object> clientInfo = Map.of("name", "oneAI", "version", "0.1.0");
            doRequest("initialize", Map.of(
                    "protocolVersion", PROTOCOL_VERSION,
                    "capabilities", Map.of(),
                    "clientInfo", clientInfo), false);
        } catch (Exception ex) {
            // 部分实现不要求握手，这里不阻断后续调用。
        }
    }

    /** MCP 允许以 SSE 形式返回单条消息，需要取出 data 行再解析。 */
    private JsonNode parse(String body) {
        try {
            String text = body == null ? "" : body.strip();
            if (text.startsWith("event:") || text.startsWith("data:")) {
                String data = null;
                for (String line : text.split("\\R")) {
                    if (line.startsWith("data:")) {
                        data = line.substring(5).strip();
                    }
                }
                if (data == null) {
                    throw ApiException.upstream("MCP 返回了无法解析的事件流");
                }
                return objectMapper.readTree(data);
            }
            return objectMapper.readTree(text);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.upstream("MCP 返回内容不是合法 JSON：" + truncate(body));
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return Map.of();
        }
        return objectMapper.convertValue(node, Map.class);
    }

    private static String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 200 ? value : value.substring(0, 200) + "...";
    }
}
