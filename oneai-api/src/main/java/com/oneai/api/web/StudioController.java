package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.account.QuotaService;
import com.oneai.ai.agent.AgentStep;
import com.oneai.common.api.ApiError;
import com.oneai.common.api.ApiResult;
import com.oneai.common.error.ApiException;
import com.oneai.common.sse.Sse;
import com.oneai.contract.studio.StudioDtos.AgentChatRequest;
import com.oneai.contract.studio.StudioDtos.AgentRunDetailView;
import com.oneai.contract.studio.StudioDtos.AgentRunSummaryView;
import com.oneai.contract.studio.StudioDtos.AgentRunView;
import com.oneai.contract.studio.StudioDtos.AgentStepView;
import com.oneai.contract.studio.StudioDtos.AppView;
import com.oneai.contract.studio.StudioDtos.ChatFeedbackRequest;
import com.oneai.contract.studio.StudioDtos.ChatLogView;
import com.oneai.contract.studio.StudioDtos.CreateAppRequest;
import com.oneai.contract.studio.StudioDtos.CreateTriggerRequest;
import com.oneai.contract.studio.StudioDtos.OverviewView;
import com.oneai.contract.studio.StudioDtos.PortalView;
import com.oneai.contract.studio.StudioDtos.ReplayRunRequest;
import com.oneai.contract.studio.StudioDtos.RunWorkflowRequest;
import com.oneai.contract.studio.StudioDtos.ToolView;
import com.oneai.contract.studio.StudioDtos.TriggerView;
import com.oneai.contract.studio.StudioDtos.UpdateAppRequest;
import com.oneai.contract.studio.StudioDtos.WorkflowRunView;
import com.oneai.studio.AgentChatService;
import com.oneai.studio.AgentRunService;
import com.oneai.studio.AppService;
import com.oneai.studio.ChatLogService;
import com.oneai.studio.OverviewService;
import com.oneai.studio.PortalService;
import com.oneai.studio.TriggerService;
import com.oneai.studio.UnifiedChatService;
import com.oneai.studio.WorkflowEngine;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 应用编排 API：工作台概览、应用 CRUD、工作流运行与历史、触发器、对话日志、Agent 流式对话。
 */
@RestController
@RequestMapping("/api/v1/studio")
public class StudioController {

    private static final Logger log = LoggerFactory.getLogger(StudioController.class);

    private final AppService appService;
    private final WorkflowEngine workflowEngine;
    private final AgentChatService agentChatService;
    private final AgentRunService agentRunService;
    private final OverviewService overviewService;
    private final ChatLogService chatLogService;
    private final TriggerService triggerService;
    private final QuotaService quotaService;
    private final PortalService portalService;
    private final UnifiedChatService unifiedChatService;
    private final Executor chatStreamExecutor;

    public StudioController(AppService appService, WorkflowEngine workflowEngine,
                            AgentChatService agentChatService, AgentRunService agentRunService,
                            OverviewService overviewService,
                            ChatLogService chatLogService, TriggerService triggerService,
                            QuotaService quotaService, PortalService portalService,
                            UnifiedChatService unifiedChatService,
                            @Qualifier("chatStreamExecutor") Executor chatStreamExecutor) {
        this.appService = appService;
        this.workflowEngine = workflowEngine;
        this.agentChatService = agentChatService;
        this.agentRunService = agentRunService;
        this.overviewService = overviewService;
        this.chatLogService = chatLogService;
        this.triggerService = triggerService;
        this.quotaService = quotaService;
        this.portalService = portalService;
        this.unifiedChatService = unifiedChatService;
        this.chatStreamExecutor = chatStreamExecutor;
    }

    /** 门户：已发布应用列表，供终端用户直接进入对话。 */
    @GetMapping("/portal")
    public ApiResult<PortalView> portal(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), portalService.portal(AuthContext.tenantId()));
    }

    @GetMapping("/overview")
    public ApiResult<OverviewView> overview(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), overviewService.overview(AuthContext.tenantId()));
    }

    @GetMapping("/apps")
    public ApiResult<List<AppView>> apps(@RequestParam(required = false) String type,
                                         HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), appService.list(AuthContext.tenantId(), type));
    }

    @PostMapping("/apps")
    public ApiResult<AppView> createApp(@Valid @RequestBody CreateAppRequest request,
                                        HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), appService.create(AuthContext.tenantId(), request));
    }

    @GetMapping("/apps/{appId}")
    public ApiResult<AppView> app(@PathVariable String appId, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), appService.get(AuthContext.tenantId(), appId));
    }

    @PutMapping("/apps/{appId}")
    public ApiResult<AppView> updateApp(@PathVariable String appId,
                                        @Valid @RequestBody UpdateAppRequest request,
                                        HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                appService.update(AuthContext.tenantId(), appId, request));
    }

    @DeleteMapping("/apps/{appId}")
    public ApiResult<Void> deleteApp(@PathVariable String appId, HttpServletRequest servletRequest) {
        appService.delete(AuthContext.tenantId(), appId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/apps/{appId}/workflow/run")
    public ApiResult<WorkflowRunView> runWorkflow(@PathVariable String appId,
                                                  @Valid @RequestBody(required = false) RunWorkflowRequest request,
                                                  HttpServletRequest servletRequest) {
        String input = request == null ? "" : request.input();
        return ApiResult.ok(RequestIds.of(servletRequest),
                workflowEngine.run(AuthContext.tenantId(), appId, input));
    }

    @GetMapping("/apps/{appId}/runs")
    public ApiResult<List<WorkflowRunView>> runs(@PathVariable String appId,
                                                 HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                workflowEngine.history(AuthContext.tenantId(), appId));
    }

    /** 断点重跑：从指定节点继续，之前节点的输出直接复用。 */
    @PostMapping("/apps/{appId}/runs/{runId}/replay")
    public ApiResult<WorkflowRunView> replay(@PathVariable String appId, @PathVariable String runId,
                                             @RequestBody(required = false) ReplayRunRequest request,
                                             HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), workflowEngine.replay(AuthContext.tenantId(),
                appId, runId, request == null ? null : request.fromNodeId()));
    }

    @GetMapping("/apps/{appId}/logs")
    public ApiResult<List<ChatLogView>> logs(@PathVariable String appId, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                chatLogService.list(AuthContext.tenantId(), appId));
    }

    @PostMapping("/logs/{logId}/feedback")
    public ApiResult<ChatLogView> feedback(@PathVariable String logId,
                                           @Valid @RequestBody ChatFeedbackRequest request,
                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                chatLogService.feedback(AuthContext.tenantId(), logId, request));
    }

    @GetMapping("/apps/{appId}/triggers")
    public ApiResult<List<TriggerView>> triggers(@PathVariable String appId, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                triggerService.list(AuthContext.tenantId(), appId));
    }

    @PostMapping("/apps/{appId}/triggers")
    public ApiResult<TriggerView> createTrigger(@PathVariable String appId,
                                                @Valid @RequestBody CreateTriggerRequest request,
                                                HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                triggerService.create(AuthContext.tenantId(), appId, request));
    }

    @PostMapping("/triggers/{triggerId}/enabled")
    public ApiResult<TriggerView> toggleTrigger(@PathVariable String triggerId,
                                                @RequestParam boolean enabled,
                                                HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                triggerService.setEnabled(AuthContext.tenantId(), triggerId, enabled));
    }

    @DeleteMapping("/triggers/{triggerId}")
    public ApiResult<Void> deleteTrigger(@PathVariable String triggerId, HttpServletRequest servletRequest) {
        triggerService.delete(AuthContext.tenantId(), triggerId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping(value = "/apps/{appId}/completions", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter completions(@PathVariable String appId,
                                  @Valid @RequestBody AgentChatRequest request) {
        String tenantId = AuthContext.tenantId();
        String userId = AuthContext.userId() == null ? "service" : AuthContext.userId();
        quotaService.check(tenantId);

        SseEmitter emitter = new SseEmitter(0L);
        boolean workflow = UnifiedChatService.TYPE_WORKFLOW.equals(
                appService.require(tenantId, appId).getType());
        if (agentChatService.toolCallingAvailable()) {
            // 真实工具调用：先发引用，再逐步推送 thought / tool_call / tool_result，最后给出答案
            chatStreamExecutor.execute(() -> {
                try {
                    AgentChatService.AgentRun run = agentChatService.runWithTools(tenantId, userId, appId,
                            request, step -> sendStep(emitter, step),
                            preparation -> send(emitter, Sse.EVENT_CITATIONS,
                                    preparation.citations(), MediaType.APPLICATION_JSON));
                    send(emitter, Sse.EVENT_DELTA, run.result().output(), MediaType.TEXT_PLAIN);
                    Map<String, Object> usage = new LinkedHashMap<>();
                    usage.put("runId", run.runId());
                    usage.put("promptTokens", run.result().promptTokens());
                    usage.put("completionTokens", run.result().completionTokens());
                    usage.put("steps", run.result().steps().size());
                    send(emitter, Sse.EVENT_DONE, usage, MediaType.APPLICATION_JSON);
                    emitter.complete();
                } catch (Exception ex) {
                    failEmitter(emitter, "agent stream failed", ex);
                }
            });
            return emitter;
        }

        chatStreamExecutor.execute(() -> {
            try {
                String logId = null;
                if (workflow) {
                    // 工作流一次性产出，把结果切成片段以保持与对话应用一致的事件序列
                    unifiedChatService.streamWorkflow(tenantId, appId, request,
                            citation -> send(emitter, Sse.EVENT_CITATIONS, citation, MediaType.APPLICATION_JSON),
                            delta -> send(emitter, Sse.EVENT_DELTA, delta, MediaType.TEXT_PLAIN));
                } else {
                    AgentChatService.Preparation preparation =
                            unifiedChatService.prepare(tenantId, appId, request);
                    emitter.send(SseEmitter.event().name(Sse.EVENT_CITATIONS)
                            .data(preparation.citations(), MediaType.APPLICATION_JSON));
                    String answer = agentChatService.streamAnswer(tenantId, userId, preparation, delta -> {
                        try {
                            emitter.send(SseEmitter.event().name(Sse.EVENT_DELTA)
                                    .data(delta, MediaType.TEXT_PLAIN));
                        } catch (IOException ex) {
                            throw new IllegalStateException("客户端已断开", ex);
                        }
                    });
                    logId = chatLogService.record(tenantId, appId, userId, request.message(), answer).getId();
                }
                // 对话类应用返回 logId 供前端点赞/点踩；工作流没有问答日志，返回空对象
                String donePayload = logId == null ? "{}" : "{\"logId\":\"" + logId + "\"}";
                emitter.send(SseEmitter.event().name(Sse.EVENT_DONE)
                        .data(donePayload, MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (Exception ex) {
                log.warn("app stream failed", ex);
                // 上游限流、额度耗尽等业务错误需要原样告诉用户，否则前端只能显示"生成回答失败"
                ApiException apiEx = ex instanceof ApiException known ? known : null;
                String code = apiEx == null ? "INTERNAL" : apiEx.type().name();
                String message = apiEx == null ? "生成回答失败" : apiEx.getMessage();
                try {
                    emitter.send(SseEmitter.event().name(Sse.EVENT_ERROR)
                            .data(ApiResult.fail("stream", ApiError.of(code, message)),
                                    MediaType.APPLICATION_JSON));
                } catch (IOException ignored) {
                    // 客户端已断开，无需再次写入
                }
                emitter.completeWithError(ex);
            }
        });
        return emitter;
    }

    /** 非流式 Agent 运行：一次性返回最终回答、完整轨迹与 runId。 */
    @PostMapping("/apps/{appId}/agent/run")
    public ApiResult<AgentRunView> runAgent(@PathVariable String appId,
                                            @Valid @RequestBody AgentChatRequest request,
                                            HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        String userId = AuthContext.userId() == null ? "service" : AuthContext.userId();
        AgentChatService.AgentRun run = agentChatService.runWithTools(tenantId, userId, appId, request, null, null);
        return ApiResult.ok(RequestIds.of(servletRequest), new AgentRunView(run.runId(),
                run.result().output(), toViews(run.result().steps()),
                run.preparation().citations(), run.result().promptTokens(), run.result().completionTokens()));
    }

    @GetMapping("/apps/{appId}/agent/runs")
    public ApiResult<List<AgentRunSummaryView>> agentRuns(@PathVariable String appId,
                                                          HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                agentRunService.list(AuthContext.tenantId(), appId));
    }

    @GetMapping("/apps/{appId}/tools")
    public ApiResult<List<ToolView>> appTools(@PathVariable String appId,
                                              HttpServletRequest servletRequest) {
        String userId = AuthContext.userId() == null ? "service" : AuthContext.userId();
        return ApiResult.ok(RequestIds.of(servletRequest),
                agentChatService.listTools(AuthContext.tenantId(), userId, appId));
    }

    @GetMapping("/runs/{runId}")
    public ApiResult<AgentRunDetailView> agentRun(@PathVariable String runId,
                                                  HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                agentRunService.detail(AuthContext.tenantId(), runId));
    }

    private void sendStep(SseEmitter emitter, AgentStep step) {
        if ("TOOL_CALL".equals(step.type())) {
            Map<String, Object> call = new LinkedHashMap<>();
            call.put("seq", step.seq());
            call.put("name", step.toolName());
            call.put("arguments", step.arguments());
            send(emitter, Sse.EVENT_TOOL_CALL, call, MediaType.APPLICATION_JSON);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("seq", step.seq());
            result.put("name", step.toolName());
            result.put("ok", step.ok());
            result.put("result", step.result());
            result.put("latencyMs", step.latencyMs());
            send(emitter, Sse.EVENT_TOOL_RESULT, result, MediaType.APPLICATION_JSON);
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("seq", step.seq());
        payload.put("type", step.type());
        payload.put("thought", step.thought());
        payload.put("latencyMs", step.latencyMs());
        send(emitter, Sse.EVENT_STEP, payload, MediaType.APPLICATION_JSON);
    }

    private static List<AgentStepView> toViews(List<AgentStep> steps) {
        return steps.stream()
                .map(step -> new AgentStepView(step.seq(), step.type(), step.toolName(),
                        step.arguments(), step.result(), step.latencyMs(), step.ok()))
                .toList();
    }

    private static void send(SseEmitter emitter, String event, Object data, MediaType type) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data, type));
        } catch (IOException ex) {
            throw new IllegalStateException("客户端已断开", ex);
        }
    }

    private void failEmitter(SseEmitter emitter, String logMessage, Exception ex) {
        log.warn(logMessage, ex);
        try {
            emitter.send(SseEmitter.event().name(Sse.EVENT_ERROR)
                    .data(ApiResult.fail("stream", ApiError.of("INTERNAL",
                            ex.getMessage() == null ? "生成回答失败" : ex.getMessage())),
                            MediaType.APPLICATION_JSON));
        } catch (IOException ignored) {
            // 客户端已断开，无需再次写入
        }
        emitter.completeWithError(ex);
    }
}
