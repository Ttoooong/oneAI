package com.oneai.api.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.account.AuthContext;
import com.oneai.account.QuotaService;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.common.error.ApiException;
import com.oneai.contract.openai.OpenAiDtos.OpenAiChatRequest;
import com.oneai.contract.openai.OpenAiDtos.OpenAiMessage;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.UsageRecordRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * OpenAI 兼容端点：/v1/models 与 /v1/chat/completions。
 *
 * <p>响应体严格使用 OpenAI 结构（不包一层 ApiResult），方便现有 SDK 直接接入；
 * 鉴权复用 API Key，计费与配额与站内对话一致。
 */
@RestController
@RequestMapping("/v1")
public class OpenAiController {

    private static final Logger log = LoggerFactory.getLogger(OpenAiController.class);

    private final ChatModel chatModel;
    private final QuotaService quotaService;
    private final UsageRecordRepository usageRepository;
    private final ObjectMapper objectMapper;
    private final java.util.concurrent.Executor streamExecutor;

    public OpenAiController(ChatModel chatModel, QuotaService quotaService,
                            UsageRecordRepository usageRepository, ObjectMapper objectMapper,
                            @Qualifier("chatStreamExecutor") java.util.concurrent.Executor streamExecutor) {
        this.chatModel = chatModel;
        this.quotaService = quotaService;
        this.usageRepository = usageRepository;
        this.objectMapper = objectMapper;
        this.streamExecutor = streamExecutor;
    }

    @GetMapping("/models")
    public Map<String, Object> models() {
        return Map.of(
                "object", "list",
                "data", List.of(Map.of(
                        "id", chatModel.name(),
                        "object", "model",
                        "created", Instant.now().getEpochSecond(),
                        "owned_by", "oneai")));
    }

    @PostMapping(value = "/chat/completions")
    public Object completions(@RequestBody OpenAiChatRequest request, HttpServletRequest servletRequest) {
        try {
            String tenantId = AuthContext.tenantId();
            String userId = AuthContext.userId() == null ? "service" : AuthContext.userId();
            if (request == null || request.messages() == null || request.messages().isEmpty()) {
                throw ApiException.validation("messages 不能为空");
            }
            quotaService.checkAndAcquire(tenantId);
            List<ModelMessage> messages = toMessages(request.messages());
            String model = request.model() == null || request.model().isBlank()
                    ? chatModel.name() : request.model();
            String id = "chatcmpl-" + UUID.randomUUID().toString().replace("-", "");

            if (Boolean.TRUE.equals(request.stream())) {
                return stream(tenantId, userId, id, model, messages);
            }
            StringBuilder answer = new StringBuilder();
            chatModel.stream(messages, answer::append);
            String content = answer.toString();
            int promptTokens = messages.stream()
                    .mapToInt(message -> TokenCounter.estimate(message.content())).sum();
            int completionTokens = TokenCounter.estimate(content);
            recordUsage(tenantId, userId, promptTokens, completionTokens);

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("id", id);
            response.put("object", "chat.completion");
            response.put("created", Instant.now().getEpochSecond());
            response.put("model", model);
            response.put("choices", List.of(Map.of(
                    "index", 0,
                    "message", Map.of("role", "assistant", "content", content),
                    "finish_reason", "stop")));
            response.put("usage", Map.of(
                    "prompt_tokens", promptTokens,
                    "completion_tokens", completionTokens,
                    "total_tokens", promptTokens + completionTokens));
            return response;
        } catch (ApiException ex) {
            return error(ex);
        } catch (Exception ex) {
            log.warn("openai compatible request failed", ex);
            return error(ApiException.upstream("生成失败：" + ex.getMessage()));
        }
    }

    private SseEmitter stream(String tenantId, String userId, String id, String model,
                              List<ModelMessage> messages) {
        SseEmitter emitter = new SseEmitter(0L);
        long created = Instant.now().getEpochSecond();
        StringBuilder answer = new StringBuilder();
        streamExecutor.execute(() -> {
            try {
                emitter.send(SseEmitter.event().data(json(chunk(id, created, model,
                        Map.of("role", "assistant"), null)), MediaType.TEXT_PLAIN));
                chatModel.stream(messages, delta -> {
                    answer.append(delta);
                    try {
                        emitter.send(SseEmitter.event().data(
                                json(chunk(id, created, model, Map.of("content", delta), null)),
                                MediaType.TEXT_PLAIN));
                    } catch (IOException ex) {
                        throw new UncheckedIOException(ex);
                    }
                });
                emitter.send(SseEmitter.event().data(json(chunk(id, created, model, Map.of(), "stop")),
                        MediaType.TEXT_PLAIN));
                emitter.send(SseEmitter.event().data("[DONE]", MediaType.TEXT_PLAIN));
                emitter.complete();

                int promptTokens = messages.stream()
                        .mapToInt(message -> TokenCounter.estimate(message.content())).sum();
                recordUsage(tenantId, userId, promptTokens, TokenCounter.estimate(answer.toString()));
            } catch (Exception ex) {
                log.warn("openai compatible stream failed", ex);
                try {
                    emitter.send(SseEmitter.event().data(json(Map.of("error", Map.of(
                                    "message", ex.getMessage() == null ? "生成失败" : ex.getMessage(),
                                    "type", "server_error"))), MediaType.TEXT_PLAIN));
                    emitter.send(SseEmitter.event().data("[DONE]", MediaType.TEXT_PLAIN));
                } catch (IOException ignored) {
                    // 客户端已断开
                }
                emitter.complete();
            }
        });
        return emitter;
    }

    private Map<String, Object> chunk(String id, long created, String model,
                                      Map<String, String> delta, String finishReason) {
        Map<String, Object> choice = new LinkedHashMap<>();
        choice.put("index", 0);
        choice.put("delta", delta);
        choice.put("finish_reason", finishReason);
        Map<String, Object> chunk = new LinkedHashMap<>();
        chunk.put("id", id);
        chunk.put("object", "chat.completion.chunk");
        chunk.put("created", created);
        chunk.put("model", model);
        chunk.put("choices", List.of(choice));
        return chunk;
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "{\"error\":{\"message\":\"序列化失败\",\"type\":\"server_error\"}}";
        }
    }

    private ResponseEntity<Map<String, Object>> error(ApiException ex) {
        int status = ex.type().httpStatus().value();
        String type = status == HttpStatus.UNAUTHORIZED.value() ? "authentication_error"
                : status == HttpStatus.TOO_MANY_REQUESTS.value() ? "rate_limit_error"
                : status >= 500 ? "server_error" : "invalid_request_error";
        Map<String, Object> body = Map.of("error", Map.of(
                "message", ex.getMessage() == null ? "请求失败" : ex.getMessage(),
                "type", type,
                "code", ex.type().name().toLowerCase()));
        return ResponseEntity.status(ex.type().httpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }

    private void recordUsage(String tenantId, String userId, int promptTokens, int completionTokens) {
        UsageRecordEntity usage = new UsageRecordEntity();
        usage.setId(UUID.randomUUID().toString());
        usage.setTenantId(tenantId);
        usage.setUserId(userId);
        usage.setKind("OPENAI");
        usage.setModel(chatModel.name());
        usage.setPromptTokens(promptTokens);
        usage.setCompletionTokens(completionTokens);
        usage.setCreatedAt(Instant.now());
        usageRepository.save(usage);
    }

    private static List<ModelMessage> toMessages(List<OpenAiMessage> messages) {
        List<ModelMessage> result = new ArrayList<>();
        for (OpenAiMessage message : messages) {
            if (message == null || message.content() == null) {
                continue;
            }
            String role = message.role() == null ? "user" : message.role().strip().toLowerCase();
            result.add(new ModelMessage(role, message.content()));
        }
        if (result.isEmpty()) {
            throw ApiException.validation("messages 中没有有效内容");
        }
        return result;
    }
}
