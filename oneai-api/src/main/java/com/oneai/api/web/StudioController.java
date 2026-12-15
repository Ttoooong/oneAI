package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.account.QuotaService;
import com.oneai.common.api.ApiError;
import com.oneai.common.api.ApiResult;
import com.oneai.common.sse.Sse;
import com.oneai.contract.studio.StudioDtos.AgentChatRequest;
import com.oneai.contract.studio.StudioDtos.AppShareView;
import com.oneai.contract.studio.StudioDtos.AppView;
import com.oneai.contract.studio.StudioDtos.CreateAppShareRequest;
import com.oneai.contract.studio.StudioDtos.CreateAppRequest;
import com.oneai.contract.studio.StudioDtos.CreateWorkflowTriggerRequest;
import com.oneai.contract.studio.StudioDtos.DebugNodeRequest;
import com.oneai.contract.studio.StudioDtos.OverviewView;
import com.oneai.contract.studio.StudioDtos.PublishWorkflowRequest;
import com.oneai.contract.studio.StudioDtos.RunWorkflowRequest;
import com.oneai.contract.studio.StudioDtos.UpdateAppRequest;
import com.oneai.contract.studio.StudioDtos.UpdateAppShareRequest;
import com.oneai.contract.studio.StudioDtos.UpdateWorkflowTriggerRequest;
import com.oneai.contract.studio.StudioDtos.WorkflowDebugView;
import com.oneai.contract.studio.StudioDtos.WorkflowRunView;
import com.oneai.contract.studio.StudioDtos.WorkflowTriggerView;
import com.oneai.contract.studio.StudioDtos.WorkflowVersionView;
import com.oneai.studio.AgentChatService;
import com.oneai.studio.AppService;
import com.oneai.studio.OverviewService;
import com.oneai.studio.ShareService;
import com.oneai.studio.WorkflowEngine;
import com.oneai.studio.WorkflowTriggerService;
import com.oneai.studio.WorkflowVersionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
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
 * 应用编排 API：工作台概览、应用 CRUD、工作流运行与历史、Agent 流式对话。
 */
@RestController
@RequestMapping("/api/v1/studio")
public class StudioController {

    private static final Logger log = LoggerFactory.getLogger(StudioController.class);

    private final AppService appService;
    private final WorkflowEngine workflowEngine;
    private final AgentChatService agentChatService;
    private final OverviewService overviewService;
    private final ShareService shareService;
    private final WorkflowVersionService versionService;
    private final WorkflowTriggerService triggerService;
    private final QuotaService quotaService;
    private final Executor chatStreamExecutor;

    public StudioController(AppService appService, WorkflowEngine workflowEngine,
                            AgentChatService agentChatService, OverviewService overviewService,
                            ShareService shareService, WorkflowVersionService versionService,
                            WorkflowTriggerService triggerService, QuotaService quotaService,
                            @Qualifier("chatStreamExecutor") Executor chatStreamExecutor) {
        this.appService = appService;
        this.workflowEngine = workflowEngine;
        this.agentChatService = agentChatService;
        this.overviewService = overviewService;
        this.shareService = shareService;
        this.versionService = versionService;
        this.triggerService = triggerService;
        this.quotaService = quotaService;
        this.chatStreamExecutor = chatStreamExecutor;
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

    @GetMapping("/apps/{appId}/shares")
    public ApiResult<List<AppShareView>> shares(@PathVariable String appId,
                                                HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                shareService.list(AuthContext.tenantId(), appId));
    }

    @PostMapping("/apps/{appId}/shares")
    public ApiResult<AppShareView> createShare(@PathVariable String appId,
                                               @Valid @RequestBody(required = false) CreateAppShareRequest request,
                                               HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest), shareService.create(AuthContext.tenantId(),
                AuthContext.userId(), appId, request));
    }

    @PutMapping("/apps/{appId}/shares/{shareId}")
    public ApiResult<AppShareView> updateShare(@PathVariable String appId, @PathVariable String shareId,
                                               @Valid @RequestBody UpdateAppShareRequest request,
                                               HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                shareService.update(AuthContext.tenantId(), appId, shareId, request));
    }

    @DeleteMapping("/apps/{appId}/shares/{shareId}")
    public ApiResult<Void> deleteShare(@PathVariable String appId, @PathVariable String shareId,
                                       HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        shareService.delete(AuthContext.tenantId(), appId, shareId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @GetMapping("/apps/{appId}/runs")
    public ApiResult<List<WorkflowRunView>> runs(@PathVariable String appId,
                                                 HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                workflowEngine.history(AuthContext.tenantId(), appId));
    }

    @PostMapping("/apps/{appId}/runs/{runId}/replay")
    public ApiResult<WorkflowRunView> replay(@PathVariable String appId, @PathVariable String runId,
                                             HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                workflowEngine.replay(AuthContext.tenantId(), appId, runId));
    }

    @GetMapping("/apps/{appId}/triggers")
    public ApiResult<List<WorkflowTriggerView>> triggers(@PathVariable String appId,
                                                         HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                triggerService.list(AuthContext.tenantId(), appId));
    }

    @PostMapping("/apps/{appId}/triggers")
    public ApiResult<WorkflowTriggerView> createTrigger(
            @PathVariable String appId,
            @Valid @RequestBody CreateWorkflowTriggerRequest request,
            HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                triggerService.create(AuthContext.tenantId(), appId, request));
    }

    @PutMapping("/apps/{appId}/triggers/{triggerId}")
    public ApiResult<WorkflowTriggerView> updateTrigger(
            @PathVariable String appId, @PathVariable String triggerId,
            @Valid @RequestBody UpdateWorkflowTriggerRequest request,
            HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                triggerService.update(AuthContext.tenantId(), appId, triggerId, request));
    }

    @DeleteMapping("/apps/{appId}/triggers/{triggerId}")
    public ApiResult<Void> deleteTrigger(@PathVariable String appId, @PathVariable String triggerId,
                                         HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        triggerService.delete(AuthContext.tenantId(), appId, triggerId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/apps/{appId}/triggers/{triggerId}/run")
    public ApiResult<WorkflowRunView> runTrigger(@PathVariable String appId,
                                                 @PathVariable String triggerId,
                                                 @Valid @RequestBody(required = false) RunWorkflowRequest request,
                                                 HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), triggerService.runNow(
                AuthContext.tenantId(), appId, triggerId, request == null ? null : request.input()));
    }

    @GetMapping("/apps/{appId}/versions")
    public ApiResult<List<WorkflowVersionView>> versions(@PathVariable String appId,
                                                         HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                versionService.list(AuthContext.tenantId(), appId));
    }

    @PostMapping("/apps/{appId}/versions")
    public ApiResult<WorkflowVersionView> publish(@PathVariable String appId,
                                                  @Valid @RequestBody(required = false)
                                                  PublishWorkflowRequest request,
                                                  HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest), versionService.publish(
                AuthContext.tenantId(), AuthContext.userId(), appId, request == null ? null : request.note()));
    }

    @PostMapping("/apps/{appId}/versions/{versionId}/restore")
    public ApiResult<AppView> restore(@PathVariable String appId, @PathVariable String versionId,
                                      HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest), versionService.restore(
                AuthContext.tenantId(), AuthContext.userId(), appId, versionId));
    }

    @PostMapping("/apps/{appId}/workflow/debug")
    public ApiResult<WorkflowDebugView> debug(@PathVariable String appId,
                                              @Valid @RequestBody DebugNodeRequest request,
                                              HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), workflowEngine.debug(
                AuthContext.tenantId(), appId, request.nodeId(), request.input()));
    }

    @PostMapping(value = "/apps/{appId}/completions", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter completions(@PathVariable String appId,
                                  @Valid @RequestBody AgentChatRequest request) {
        String tenantId = AuthContext.tenantId();
        String userId = AuthContext.userId() == null ? "service" : AuthContext.userId();
        quotaService.checkAndAcquire(tenantId);

        SseEmitter emitter = new SseEmitter(0L);
        AgentChatService.Preparation preparation = agentChatService.prepare(tenantId, appId, request);

        chatStreamExecutor.execute(() -> {
            try {
                emitter.send(SseEmitter.event().name(Sse.EVENT_CITATIONS)
                        .data(preparation.citations(), MediaType.APPLICATION_JSON));
                AgentChatService.Answer answer = agentChatService.streamAnswer(tenantId, userId,
                        preparation, "CONSOLE", null, delta -> {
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
                log.warn("agent stream failed", ex);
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
}
