package com.oneai.api.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.account.AuthContext;
import com.oneai.account.QuotaService;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.common.error.ApiException;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.UsageRecordRepository;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * OpenAI 兼容端点：{@code /v1/models} 与 {@code /v1/chat/completions}。
 *
 * <p>使用 API Key（{@code oai_} 前缀）鉴权，返回裸 JSON / 裸 SSE，
 * 不使用平台的 ApiResult 包装，这样官方 SDK 可以直接对接。
 */
@RestController
@RequestMapping("/v1")
public class OpenAiController {

    private static final String MODEL = "oneai-chat";

    private final ChatModel chatModel;
    private final QuotaService quotaService;
    private final UsageRecordRepository usageRepository;
    private final ObjectMapper objectMapper;

    public OpenAiController(ChatModel chatModel, QuotaService quotaService,
                            UsageRecordRepository usageRepository, ObjectMapper objectMapper) {
        this.chatModel = chatModel;
        this.quotaService = quotaService;
        this.usageRepository = usageRepository;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/models")
    public Map<String, Object> models() {
        return Map.of("object", "list", "data", List.of(Map.of(
                "id", MODEL, "object", "model", "owned_by", "oneai", "created", Instant.now().getEpochSecond())));
    }

    @PostMapping("/chat/completions")
    public Object completions(@RequestBody Map<String, Object> body, HttpServletResponse response)
            throws IOException {
        String tenantId = AuthContext.tenantId();
        quotaService.check(tenantId);

        List<ModelMessage> messages = readMessages(body.get("messages"));
        if (messages.isEmpty()) {
            throw ApiException.validation("messages 不能为空");
        }
        boolean stream = Boolean.TRUE.equals(body.get("stream"));
        String model = body.get("model") == null ? MODEL : String.valueOf(body.get("model"));
        int promptTokens = messages.stream().mapToInt(message -> TokenCounter.estimate(message.content())).sum();
        String id = "chatcmpl-" + UUID.randomUUID().toString().replace("-", "");
        long created = Instant.now().getEpochSecond();

        if (!stream) {
            StringBuilder answer = new StringBuilder();
            chatModel.stream(messages, answer::append);
            String content = answer.toString();
            recordUsage(tenantId, promptTokens, TokenCounter.estimate(content));

            Map<String, Object> message = new LinkedHashMap<>();
            message.put("role", "assistant");
            message.put("content", content);
            Map<String, Object> choice = new LinkedHashMap<>();
            choice.put("index", 0);
            choice.put("message", message);
            choice.put("finish_reason", "stop");

            Map<String, Object> usage = new LinkedHashMap<>();
            usage.put("prompt_tokens", promptTokens);
            usage.put("completion_tokens", TokenCounter.estimate(content));
            usage.put("total_tokens", promptTokens + TokenCounter.estimate(content));

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", id);
            result.put("object", "chat.completion");
            result.put("created", created);
            result.put("model", model);
            result.put("choices", List.of(choice));
            result.put("usage", usage);
            return result;
        }

        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        response.setCharacterEncoding("UTF-8");
        PrintWriter writer = response.getWriter();
        StringBuilder answer = new StringBuilder();
        chatModel.stream(messages, delta -> {
            answer.append(delta);
            writeChunk(writer, id, created, model, delta, null);
        });
        writeChunk(writer, id, created, model, "", "stop");
        writer.write("data: [DONE]\n\n");
        writer.flush();
        recordUsage(tenantId, promptTokens, TokenCounter.estimate(answer.toString()));
        return null;
    }

    private void writeChunk(PrintWriter writer, String id, long created, String model, String delta,
                            String finishReason) {
        Map<String, Object> deltaNode = new LinkedHashMap<>();
        if (!delta.isEmpty()) {
            deltaNode.put("content", delta);
        }
        Map<String, Object> choice = new LinkedHashMap<>();
        choice.put("index", 0);
        choice.put("delta", deltaNode);
        choice.put("finish_reason", finishReason);

        Map<String, Object> chunk = new LinkedHashMap<>();
        chunk.put("id", id);
        chunk.put("object", "chat.completion.chunk");
        chunk.put("created", created);
        chunk.put("model", model);
        chunk.put("choices", List.of(choice));
        try {
            writer.write("data: " + objectMapper.writeValueAsString(chunk) + "\n\n");
            writer.flush();
        } catch (IOException ex) {
            throw new IllegalStateException("客户端已断开", ex);
        }
    }

    private List<ModelMessage> readMessages(Object raw) {
        List<ModelMessage> messages = new ArrayList<>();
        if (!(raw instanceof List<?> list)) {
            return messages;
        }
        for (Object item : list) {
            if (item instanceof Map<?, ?> message) {
                Object role = message.get("role");
                Object content = message.get("content");
                if (content == null) {
                    continue;
                }
                messages.add(new ModelMessage(role == null ? "user" : String.valueOf(role),
                        String.valueOf(content)));
            }
        }
        return messages;
    }

    private void recordUsage(String tenantId, int promptTokens, int completionTokens) {
        UsageRecordEntity usage = new UsageRecordEntity();
        usage.setId(UUID.randomUUID().toString());
        usage.setTenantId(tenantId);
        usage.setKind("OPENAI");
        usage.setModel(chatModel.name());
        usage.setPromptTokens(promptTokens);
        usage.setCompletionTokens(completionTokens);
        usage.setCreatedAt(Instant.now());
        usageRepository.save(usage);
    }
}
