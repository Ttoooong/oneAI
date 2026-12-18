package com.oneai.api.web;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.account.ApiKeyService;
import com.oneai.account.AuditService;
import com.oneai.account.AuthenticatedUser;
import com.oneai.ai.EmbeddingModel;import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.contract.model.ModelDtos.RouteView;
import com.oneai.gateway.ChatExecution;
import com.oneai.gateway.GatewayChatService;
import com.oneai.gateway.GatewayClientClosedException;
import com.oneai.gateway.GatewayUsageRecorder;
import com.oneai.gateway.ModelCatalogService;
import com.oneai.gateway.UpstreamUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * OpenAI 兼容的模型网关入口。
 *
 * <p>与平台内部 API 的区别：这里用 {@code oai_} 开放 Key 鉴权（不走 JWT 过滤器），
 * 请求/响应/流式事件严格遵循 OpenAI 协议，方便任何 OpenAI SDK 直接接入。
 *
 * <p>模型解析顺序：租户路由别名 → 默认模型。路由命中时按优先级/权重降级，并带熔断保护。
 */
@RestController
public class ModelGatewayController {

    private static final Logger log = LoggerFactory.getLogger(ModelGatewayController.class);

    private static final String OBJECT_CHUNK = "chat.completion.chunk";
    private static final String OBJECT_COMPLETION = "chat.completion";
    private static final String HEADER_MODEL = "X-OneAI-Model";
    private static final String HEADER_REQUEST_ID = "X-OneAI-Request-Id";

    private final EmbeddingModel embeddingModel;
    private final ApiKeyService apiKeyService;
    private final GatewayUsageRecorder usageRecorder;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final com.oneai.api.security.GatewayRateLimiter rateLimiter;
    private final GatewayChatService gatewayChatService;
    private final ModelCatalogService modelCatalogService;
    private final com.oneai.api.metrics.GatewayMetrics metrics;

    public ModelGatewayController(EmbeddingModel embeddingModel,
                                  ApiKeyService apiKeyService, GatewayUsageRecorder usageRecorder,
                                  AuditService auditService,
                                  ObjectMapper objectMapper,
                                  com.oneai.api.security.GatewayRateLimiter rateLimiter,
                                  GatewayChatService gatewayChatService,
                                  ModelCatalogService modelCatalogService,
                                  com.oneai.api.metrics.GatewayMetrics metrics) {
        this.embeddingModel = embeddingModel;
        this.apiKeyService = apiKeyService;
        this.usageRecorder = usageRecorder;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.rateLimiter = rateLimiter;
        this.gatewayChatService = gatewayChatService;
        this.modelCatalogService = modelCatalogService;
        this.metrics = metrics;
    }

    @PostMapping("/v1/chat/completions")
    public Object chatCompletions(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody ChatCompletionRequest request,
            HttpServletRequest servletRequest,
            jakarta.servlet.http.HttpServletResponse httpResponse) throws IOException {
        AuthenticatedUser user = authenticate(authorization);
        String tenantId = user.tenantId();
        checkRateLimit(tenantId);
        String requestId = RequestIds.of(servletRequest);
        httpResponse.setHeader(HEADER_REQUEST_ID, requestId);
        List<ModelMessage> messages = toMessages(request);
        if (messages.isEmpty()) {
            throw new GatewayException(HttpStatus.BAD_REQUEST, "messages 不能为空", "invalid_request_error");
        }
        String id = "chatcmpl-" + UUID.randomUUID().toString().replace("-", "");
        long created = Instant.now().getEpochSecond();

        if (Boolean.TRUE.equals(request.stream())) {
            // 直接写响应流：ResponseEntity 包裹 StreamingResponseBody 不会被流式处理器接管。
            // 这里阻塞一个容器线程直到上游结束；M2 后续切片会切到异步写。
            httpResponse.setStatus(HttpStatus.OK.value());
            httpResponse.setContentType("text/event-stream;charset=UTF-8");
            httpResponse.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
            OutputStream output = httpResponse.getOutputStream();
            AtomicReference<String> modelRef = new AtomicReference<>("unknown");
            ChatExecution execution;
            try {
                execution = gatewayChatService.chat(tenantId, request.model(), messages, true,
                        model -> {
                            modelRef.set(model);
                            httpResponse.setHeader(HEADER_MODEL, model);
                        },
                        delta -> writeDelta(output, id, created, modelRef.get(), delta));
            } catch (GatewayClientClosedException ex) {
                // 客户端断开：上游可能已经消耗了 token，仍要留下计量与审计痕迹。
                recordFailedChat(tenantId, user.userId(), request, requestId, modelRef.get(),
                        "客户端已断开连接");
                return null;
            } catch (UpstreamUnavailableException ex) {
                recordFailedChat(tenantId, user.userId(), request, requestId, modelRef.get(),
                        ex.getMessage());
                throw ex;
            }
            writeFrame(output, chunk(id, created, execution.model(), null, "stop"));
            writeRaw(output, "data: [DONE]\n\n");
            output.flush();
            usageRecorder.recordChat(tenantId, user.userId(), execution, requestId);
            auditChat(tenantId, user.userId(), execution, requestId);
            metrics.chat(execution.model(), execution.routed());
            return null;
        }

        ChatExecution execution;
        try {
            execution = gatewayChatService.chat(tenantId, request.model(), messages, false,
                    ignored -> {
                    }, ignored -> {
                    });
        } catch (UpstreamUnavailableException ex) {
            recordFailedChat(tenantId, user.userId(), request, requestId, request.model(),
                    ex.getMessage());
            throw ex;
        }
        httpResponse.setHeader(HEADER_MODEL, execution.model());
        usageRecorder.recordChat(tenantId, user.userId(), execution, requestId);
        auditChat(tenantId, user.userId(), execution, requestId);
        metrics.chat(execution.model(), execution.routed());

        Map<String, Object> choice = new LinkedHashMap<>();
        choice.put("index", 0);
        choice.put("message", Map.of("role", "assistant", "content", execution.content()));
        choice.put("finish_reason", "stop");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("object", OBJECT_COMPLETION);
        payload.put("created", created);
        payload.put("model", execution.model());
        payload.put("choices", List.of(choice));
        payload.put("usage", usage(execution.promptTokens(), execution.completionTokens()));
        return payload;
    }

    @PostMapping("/v1/embeddings")
    public Map<String, Object> embeddings(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody EmbeddingRequest request,
            HttpServletRequest servletRequest,
            jakarta.servlet.http.HttpServletResponse httpResponse) {
        AuthenticatedUser user = authenticate(authorization);
        String tenantId = user.tenantId();
        checkRateLimit(tenantId);
        String requestId = RequestIds.of(servletRequest);
        httpResponse.setHeader(HEADER_REQUEST_ID, requestId);
        List<String> inputs = normalizeInputs(request.input());
        if (inputs.isEmpty()) {
            throw new GatewayException(HttpStatus.BAD_REQUEST, "input 不能为空", "invalid_request_error");
        }
        List<float[]> vectors = embeddingModel.embed(inputs);
        String model = embeddingModel.name();
        httpResponse.setHeader(HEADER_MODEL, model);
        int promptTokens = inputs.stream().mapToInt(TokenCounter::estimate).sum();
        usageRecorder.recordEmbedding(tenantId, user.userId(), model, promptTokens, true, requestId);
        metrics.embedding(model);
        auditService.record(tenantId, user.userId(), "gateway.embedding", "model", model, requestId,
                Map.of("promptTokens", promptTokens, "inputs", inputs.size()));

        List<Map<String, Object>> data = new ArrayList<>(vectors.size());
        for (int i = 0; i < vectors.size(); i++) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("object", "embedding");
            item.put("index", i);
            item.put("embedding", vectors.get(i));
            data.add(item);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("object", "list");
        payload.put("data", data);
        payload.put("model", model);
        payload.put("usage", Map.of("prompt_tokens", promptTokens, "total_tokens", promptTokens));
        return payload;
    }

    /** 模型列表：默认模型 + 当前租户配置的路由别名。 */
    @GetMapping("/v1/models")
    public Map<String, Object> models(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            HttpServletRequest servletRequest,
            jakarta.servlet.http.HttpServletResponse httpResponse) {
        String tenantId = authenticate(authorization).tenantId();
        httpResponse.setHeader(HEADER_REQUEST_ID, RequestIds.of(servletRequest));
        List<Map<String, Object>> items = new ArrayList<>();
        items.add(modelItem(gatewayChatService.defaultModelName()));
        for (RouteView route : modelCatalogService.listRoutes(tenantId)) {
            if (route.enabled()) {
                items.add(modelItem(route.alias()));
            }
        }
        return Map.of("object", "list", "data", items);
    }

    private Map<String, Object> modelItem(String id) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", id);
        item.put("object", "model");
        item.put("owned_by", "oneai");
        return item;
    }

    private void writeDelta(OutputStream output, String id, long created, String model, String delta) {
        try {
            writeFrame(output, chunk(id, created, model, delta, null));
        } catch (IOException ex) {
            throw new GatewayClientClosedException(ex);
        }
    }

    private Map<String, Object> chunk(String id, long created, String model, String content,
                                      String finishReason) {
        Map<String, Object> delta = new LinkedHashMap<>();
        if (content != null) {
            delta.put("content", content);
        }
        Map<String, Object> choice = new LinkedHashMap<>();
        choice.put("index", 0);
        choice.put("delta", delta);
        choice.put("finish_reason", finishReason);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("object", OBJECT_CHUNK);
        payload.put("created", created);
        payload.put("model", model);
        payload.put("choices", List.of(choice));
        return payload;
    }

    private void writeFrame(OutputStream output, Map<String, Object> payload) throws IOException {
        writeRaw(output, "data: " + objectMapper.writeValueAsString(payload) + "\n\n");
    }

    private static void writeRaw(OutputStream output, String text) throws IOException {
        output.write(text.getBytes(StandardCharsets.UTF_8));
        output.flush();
    }

    private void checkRateLimit(String tenantId) {
        if (!rateLimiter.tryAcquire(tenantId)) {
            throw new GatewayException(HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁，请稍后重试",
                    "rate_limit_error", 1);
        }
    }

    private AuthenticatedUser authenticate(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new GatewayException(HttpStatus.UNAUTHORIZED, "缺少 API Key", "invalid_request_error");
        }
        String plainKey = authorization.substring("Bearer ".length()).trim();
        return apiKeyService.authenticate(plainKey)
                .orElseThrow(() -> new GatewayException(HttpStatus.UNAUTHORIZED, "API Key 无效",
                        "invalid_request_error"));
    }

    private void auditChat(String tenantId, String actorId, ChatExecution execution,
                           String requestId) {
        auditService.record(tenantId, actorId, "gateway.chat", "model", execution.model(),
                requestId, Map.of(
                        "promptTokens", execution.promptTokens(),
                        "completionTokens", execution.completionTokens(),
                        "estimated", execution.estimatedUsage(),
                        "routeAlias", execution.routeAlias() == null ? "" : execution.routeAlias()));
    }

    /**
     * 失败调用的兜底计量与审计。
     *
     * <p>上游失败时可能已经消耗了 token（流式输出中断尤其如此），如果直接抛出，
     * 这部分消耗既不计费也没有留痕，会形成「免费且不可见」的调用。
     * 这里按请求内容估算 token 并落一条用量与审计记录。
     */
    private void recordFailedChat(String tenantId, String actorId, ChatCompletionRequest request,
                                  String requestId, String model, String error) {
        String modelName = model == null || model.isBlank() ? "unknown" : model;
        try {
            int promptTokens = request.messages() == null ? 0
                    : request.messages().stream()
                            .filter(message -> message.content() != null)
                            .mapToInt(message -> TokenCounter.estimate(textOf(message.content())))
                            .sum();
            usageRecorder.recordChat(tenantId, actorId, new ChatExecution(
                    null, modelName, null, null, "", promptTokens, 0, true), requestId);
        } catch (RuntimeException ex) {
            log.warn("网关失败调用的用量记录写入失败 model={}", modelName, ex);
        }
        try {
            auditService.record(tenantId, actorId, "gateway.chat.failed", "model", modelName,
                    requestId, Map.of(
                            "error", error == null ? "未知错误" : error,
                            "status", "FAILED"));
        } catch (RuntimeException ex) {
            log.warn("网关失败调用的审计写入失败 model={}", modelName, ex);
        }
    }

    private static List<ModelMessage> toMessages(ChatCompletionRequest request) {
        if (request.messages() == null) {
            return List.of();
        }
        return request.messages().stream()
                .filter(message -> message.role() != null && message.content() != null)
                .map(message -> new ModelMessage(message.role(), textOf(message.content())))
                .toList();
    }

    /** OpenAI 多模态消息的 content 可能是字符串，也可能是分段数组；这里只取文本段。 */
    private static String textOf(Object content) {
        if (content instanceof String text) {
            return text;
        }
        if (content instanceof List<?> parts) {
            StringBuilder sb = new StringBuilder();
            for (Object part : parts) {
                if (part instanceof Map<?, ?> map && map.get("text") != null) {
                    sb.append(map.get("text"));
                }
            }
            return sb.toString();
        }
        return String.valueOf(content);
    }

    private static List<String> normalizeInputs(Object input) {
        if (input == null) {
            return List.of();
        }
        if (input instanceof String text) {
            return text.isBlank() ? List.of() : List.of(text);
        }
        if (input instanceof List<?> list) {
            return list.stream().filter(item -> item != null).map(String::valueOf)
                    .filter(value -> !value.isBlank()).toList();
        }
        return List.of(String.valueOf(input));
    }

    private static Map<String, Object> usage(int promptTokens, int completionTokens) {
        Map<String, Object> usage = new LinkedHashMap<>();
        usage.put("prompt_tokens", promptTokens);
        usage.put("completion_tokens", completionTokens);
        usage.put("total_tokens", promptTokens + completionTokens);
        return usage;
    }

    @ExceptionHandler(UpstreamUnavailableException.class)
    public ResponseEntity<Map<String, Object>> handleUpstream(UpstreamUnavailableException ex) {
        metrics.error("upstream");
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("error", Map.of(
                        "message", ex.getMessage(),
                        "type", "upstream_error",
                        "code", HttpStatus.BAD_GATEWAY.value())));
    }

    @ExceptionHandler(GatewayException.class)
    public ResponseEntity<Map<String, Object>> handleGateway(GatewayException ex) {
        metrics.error(ex.type());
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(ex.status())
                .contentType(MediaType.APPLICATION_JSON);
        if (ex.retryAfterSeconds() > 0) {
            builder.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds()));
        }
        return builder.body(Map.of("error", Map.of(
                "message", ex.getMessage(),
                "type", ex.type(),
                "code", ex.status().value())));
    }

    static final class GatewayException extends RuntimeException {
        private final HttpStatus status;
        private final String type;
        private final int retryAfterSeconds;

        GatewayException(HttpStatus status, String message, String type) {
            this(status, message, type, 0);
        }

        GatewayException(HttpStatus status, String message, String type, int retryAfterSeconds) {
            super(message);
            this.status = status;
            this.type = type;
            this.retryAfterSeconds = retryAfterSeconds;
        }

        HttpStatus status() {
            return status;
        }

        String type() {
            return type;
        }

        int retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChatCompletionRequest(String model, List<ChatMessage> messages, Boolean stream,
                                        Double temperature, Integer max_tokens) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChatMessage(String role, Object content) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EmbeddingRequest(String model, Object input) {
    }
}
