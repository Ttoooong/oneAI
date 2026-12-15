package com.oneai.api.web;

import com.oneai.chat.ChatLogService;
import com.oneai.common.api.ApiError;
import com.oneai.common.api.ApiResult;
import com.oneai.common.sse.Sse;
import com.oneai.contract.chat.ChatDtos.ChatLogView;
import com.oneai.contract.chat.ChatDtos.FeedbackRequest;
import com.oneai.contract.studio.StudioDtos.AgentChatRequest;
import com.oneai.contract.studio.StudioDtos.PublicChatRequest;
import com.oneai.contract.studio.StudioDtos.PublicShareView;
import com.oneai.contract.studio.StudioDtos.RunWorkflowRequest;
import com.oneai.contract.studio.StudioDtos.WorkflowRunView;
import com.oneai.studio.AgentChatService;
import com.oneai.studio.ShareService;
import com.oneai.studio.WorkflowEngine;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 应用公开访问：分享页、嵌入脚本与免登录对话。
 *
 * <p>该组接口不依赖登录态，凭分享 token 访问；停用、过期或密码错误时分别返回 404/401，
 * 不泄露应用与租户信息。
 */
@RestController
@RequestMapping("/api/v1/public")
public class PublicShareController {

    private static final Logger log = LoggerFactory.getLogger(PublicShareController.class);
    private static final String PASSWORD_HEADER = "X-Share-Password";

    private final ShareService shareService;
    private final AgentChatService agentChatService;
    private final WorkflowEngine workflowEngine;
    private final ChatLogService chatLogService;
    private final Executor chatStreamExecutor;

    public PublicShareController(ShareService shareService, AgentChatService agentChatService,
                                 WorkflowEngine workflowEngine, ChatLogService chatLogService,
                                 @Qualifier("chatStreamExecutor") Executor chatStreamExecutor) {
        this.shareService = shareService;
        this.agentChatService = agentChatService;
        this.workflowEngine = workflowEngine;
        this.chatLogService = chatLogService;
        this.chatStreamExecutor = chatStreamExecutor;
    }

    @GetMapping("/shares/{token}")
    public ApiResult<PublicShareView> share(@PathVariable String token, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), shareService.publicView(token));
    }

    /** 校验访问密码。分享页先调用该接口解锁，再开始对话。 */
    @PostMapping("/shares/{token}/verify")
    public ApiResult<PublicShareView> verify(@PathVariable String token,
                                             @RequestHeader(value = PASSWORD_HEADER, required = false)
                                             String password,
                                             HttpServletRequest servletRequest) {
        shareService.checkRate(token);
        shareService.resolve(token, password, true);
        return ApiResult.ok(RequestIds.of(servletRequest), shareService.publicView(token));
    }

    @PostMapping(value = "/shares/{token}/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@PathVariable String token,
                           @RequestHeader(value = PASSWORD_HEADER, required = false) String password,
                           @Valid @RequestBody PublicChatRequest request) {
        shareService.checkRate(token);
        ShareService.Resolved resolved = shareService.resolve(token, password, true);
        String tenantId = resolved.share().getTenantId();
        String shareId = resolved.share().getId();

        AgentChatRequest agentRequest = new AgentChatRequest(request.message(), request.history(), null,
                null, null);
        SseEmitter emitter = new SseEmitter(0L);
        AgentChatService.Preparation preparation =
                agentChatService.prepare(tenantId, resolved.app().getId(), agentRequest);
        shareService.recordAccess(shareId);

        chatStreamExecutor.execute(() -> {
            try {
                emitter.send(SseEmitter.event().name(Sse.EVENT_CITATIONS)
                        .data(preparation.citations(), MediaType.APPLICATION_JSON));
                AgentChatService.Answer answer = agentChatService.streamAnswer(tenantId, "share", preparation,
                        "SHARE", shareId, delta -> {
                            try {
                                emitter.send(SseEmitter.event().name(Sse.EVENT_DELTA)
                                        .data(delta, MediaType.TEXT_PLAIN));
                            } catch (IOException ex) {
                                throw new IllegalStateException("客户端已断开", ex);
                            }
                        });
                emitter.send(SseEmitter.event().name(Sse.EVENT_DONE)
                        .data(Map.of("logId", answer.logId()), MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (Exception ex) {
                log.warn("public share stream failed token={}", token, ex);
                try {
                    emitter.send(SseEmitter.event().name(Sse.EVENT_ERROR)
                            .data(ApiResult.fail("stream", ApiError.of("INTERNAL", "生成回答失败")),
                                    MediaType.APPLICATION_JSON));
                } catch (IOException ignored) {
                    // 客户端已断开，无需再次写入
                }
                emitter.completeWithError(ex);
            }
        });
        return emitter;
    }

    @PostMapping("/shares/{token}/workflow/run")
    public ApiResult<WorkflowRunView> runWorkflow(@PathVariable String token,
                                                  @RequestHeader(value = PASSWORD_HEADER, required = false)
                                                  String password,
                                                  @Valid @RequestBody(required = false) RunWorkflowRequest request,
                                                  HttpServletRequest servletRequest) {
        shareService.checkRate(token);
        ShareService.Resolved resolved = shareService.resolve(token, password, true);
        shareService.recordAccess(resolved.share().getId());
        String input = request == null ? "" : request.input();
        return ApiResult.ok(RequestIds.of(servletRequest), workflowEngine.run(
                resolved.share().getTenantId(), resolved.app().getId(), input));
    }

    /** 分享页点赞/点踩，只允许操作本次分享产生的对话。 */
    @PostMapping("/shares/{token}/logs/{logId}/feedback")
    public ApiResult<ChatLogView> feedback(@PathVariable String token, @PathVariable String logId,
                                           @RequestHeader(value = PASSWORD_HEADER, required = false)
                                           String password,
                                           @Valid @RequestBody FeedbackRequest request,
                                           HttpServletRequest servletRequest) {
        shareService.checkRate(token);
        ShareService.Resolved resolved = shareService.resolve(token, password, true);
        return ApiResult.ok(RequestIds.of(servletRequest), chatLogService.feedbackByShare(
                resolved.share().getTenantId(), resolved.share().getId(), logId,
                request.value(), request.note()));
    }

    /** 嵌入脚本：向目标容器注入一个指向分享页的 iframe。 */
    @GetMapping(value = "/shares/{token}/embed.js", produces = "application/javascript;charset=UTF-8")
    public String embed(@PathVariable String token) {
        shareService.publicView(token);
        return """
                (function () {
                  var token = %s;
                  var current = document.currentScript;
                  var origin = window.location.origin;
                  if (current && current.src) {
                    try { origin = new URL(current.src).origin; } catch (e) { /* 保持默认同源 */ }
                  }
                  var holder = document.getElementById("oneai-share-" + token);
                  if (!holder) {
                    holder = document.createElement("div");
                    holder.id = "oneai-share-" + token;
                    (current && current.parentNode) ? current.parentNode.insertBefore(holder, current) : document.body.appendChild(holder);
                  }
                  var frame = document.createElement("iframe");
                  frame.src = origin + "/share/" + token + "?embed=1";
                  frame.title = "oneAI";
                  frame.style.width = "100%%";
                  frame.style.height = "640px";
                  frame.style.border = "0";
                  frame.style.borderRadius = "12px";
                  holder.innerHTML = "";
                  holder.appendChild(frame);
                })();
                """.formatted("\"" + token.replace("\"", "") + "\"");
    }
}
