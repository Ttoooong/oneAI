package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiError;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.chat.ChatDtos.ChatRequest;
import com.oneai.contract.chat.ChatDtos.CreateSessionRequest;
import com.oneai.contract.chat.ChatDtos.MessageView;
import com.oneai.contract.chat.ChatDtos.SessionView;
import com.oneai.chat.ChatPreparation;
import com.oneai.chat.ChatService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 会话管理与流式对话补全。
 */
@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ChatService chatService;
    private final Executor chatStreamExecutor;

    public ChatController(ChatService chatService,
                          @Qualifier("chatStreamExecutor") Executor chatStreamExecutor) {
        this.chatService = chatService;
        this.chatStreamExecutor = chatStreamExecutor;
    }

    @PostMapping("/sessions")
    public ApiResult<SessionView> createSession(@Valid @RequestBody(required = false) CreateSessionRequest request,
                                                HttpServletRequest servletRequest) {
        String title = request == null ? null : request.title();
        String userId = AuthContext.userId() == null ? "service" : AuthContext.userId();
        return ApiResult.ok(RequestIds.of(servletRequest),
                chatService.createSession(AuthContext.tenantId(), userId, title));
    }

    @GetMapping("/sessions")
    public ApiResult<List<SessionView>> sessions(HttpServletRequest servletRequest) {
        String userId = AuthContext.userId() == null ? "service" : AuthContext.userId();
        return ApiResult.ok(RequestIds.of(servletRequest),
                chatService.listSessions(AuthContext.tenantId(), userId));
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public ApiResult<List<MessageView>> messages(@PathVariable String sessionId,
                                                 HttpServletRequest servletRequest) {
        String userId = AuthContext.userId() == null ? "service" : AuthContext.userId();
        return ApiResult.ok(RequestIds.of(servletRequest),
                chatService.listMessages(AuthContext.tenantId(), userId, sessionId));
    }

    @PostMapping(value = "/completions", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter completions(@Valid @RequestBody ChatRequest request) {
        String tenantId = AuthContext.tenantId();
        // API Key 调用没有具体用户，用固定标识隔离服务账号的会话。
        String userId = AuthContext.userId() == null ? "service" : AuthContext.userId();

        SseEmitter emitter = new SseEmitter(0L);
        ChatPreparation preparation = chatService.prepare(tenantId, userId, request);

        chatStreamExecutor.execute(() -> {
            try {
                emitter.send(SseEmitter.event()
                        .name(com.oneai.common.sse.Sse.EVENT_CITATIONS)
                        .data(preparation.citations(), MediaType.APPLICATION_JSON));
                chatService.streamAnswer(tenantId, userId, preparation, delta -> {
                    try {
                        emitter.send(SseEmitter.event()
                                .name(com.oneai.common.sse.Sse.EVENT_DELTA)
                                .data(delta, MediaType.TEXT_PLAIN));
                    } catch (IOException ex) {
                        throw new IllegalStateException("客户端已断开", ex);
                    }
                });
                emitter.send(SseEmitter.event()
                        .name(com.oneai.common.sse.Sse.EVENT_ONTOLOGY)
                        .data(preparation.ontologyEvidence(), MediaType.APPLICATION_JSON));
                emitter.send(SseEmitter.event()
                        .name(com.oneai.common.sse.Sse.EVENT_DONE)
                        .data("{}", MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (Exception ex) {
                log.warn("chat stream failed", ex);
                try {
                    emitter.send(SseEmitter.event()
                            .name(com.oneai.common.sse.Sse.EVENT_ERROR)
                            .data(ApiResult.fail("stream",
                                    ApiError.of("INTERNAL", "生成回答失败")), MediaType.APPLICATION_JSON));
                } catch (IOException ignored) {
                    // 客户端已断开，无需再次写入
                }
                emitter.completeWithError(ex);
            }
        });
        return emitter;
    }
}
