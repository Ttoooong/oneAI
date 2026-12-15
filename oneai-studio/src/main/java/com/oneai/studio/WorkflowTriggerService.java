package com.oneai.studio;

import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.StudioDtos.CreateWorkflowTriggerRequest;
import com.oneai.contract.studio.StudioDtos.UpdateWorkflowTriggerRequest;
import com.oneai.contract.studio.StudioDtos.WorkflowRunView;
import com.oneai.contract.studio.StudioDtos.WorkflowTriggerView;
import com.oneai.dal.entity.WorkflowTriggerEntity;
import com.oneai.dal.repo.WorkflowTriggerRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作流触发器：定时任务与 Webhook。
 *
 * <p>触发执行复用同一套引擎与运行记录，便于在画布的历史面板里统一排查。
 */
@Service
public class WorkflowTriggerService {

    private static final Logger log = LoggerFactory.getLogger(WorkflowTriggerService.class);
    private static final int MIN_INTERVAL_MINUTES = 1;

    private final WorkflowTriggerRepository triggerRepository;
    private final AppService appService;
    private final WorkflowEngine workflowEngine;

    public WorkflowTriggerService(WorkflowTriggerRepository triggerRepository, AppService appService,
                                  WorkflowEngine workflowEngine) {
        this.triggerRepository = triggerRepository;
        this.appService = appService;
        this.workflowEngine = workflowEngine;
    }

    @Transactional(readOnly = true)
    public List<WorkflowTriggerView> list(String tenantId, String appId) {
        requireWorkflow(tenantId, appId);
        return triggerRepository.findByTenantIdAndAppIdOrderByCreatedAtDesc(tenantId, appId).stream()
                .map(WorkflowTriggerService::toView)
                .toList();
    }

    @Transactional
    public WorkflowTriggerView create(String tenantId, String appId, CreateWorkflowTriggerRequest request) {
        requireWorkflow(tenantId, appId);
        String type = normalizeType(request.type());
        WorkflowTriggerEntity entity = new WorkflowTriggerEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setAppId(appId);
        entity.setType(type);
        entity.setName(request.name() == null || request.name().isBlank()
                ? (type.equals("SCHEDULE") ? "定时任务" : "Webhook") : request.name().strip());
        entity.setIntervalMinutes("SCHEDULE".equals(type)
                ? Math.max(MIN_INTERVAL_MINUTES, request.intervalMinutes() == null ? 60
                : request.intervalMinutes()) : null);
        entity.setToken(randomToken());
        entity.setInput(request.input());
        entity.setEnabled(request.enabled() == null || request.enabled());
        Instant now = Instant.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        triggerRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public WorkflowTriggerView update(String tenantId, String appId, String triggerId,
                                      UpdateWorkflowTriggerRequest request) {
        WorkflowTriggerEntity entity = require(tenantId, appId, triggerId);
        if (request.name() != null && !request.name().isBlank()) {
            entity.setName(request.name().strip());
        }
        if (request.intervalMinutes() != null && "SCHEDULE".equals(entity.getType())) {
            entity.setIntervalMinutes(Math.max(MIN_INTERVAL_MINUTES, request.intervalMinutes()));
        }
        if (request.input() != null) {
            entity.setInput(request.input());
        }
        if (request.enabled() != null) {
            entity.setEnabled(request.enabled());
        }
        entity.setUpdatedAt(Instant.now());
        triggerRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public void delete(String tenantId, String appId, String triggerId) {
        triggerRepository.delete(require(tenantId, appId, triggerId));
    }

    /** 控制台手动触发一次，便于验证配置。 */
    public WorkflowRunView runNow(String tenantId, String appId, String triggerId, String input) {
        WorkflowTriggerEntity entity = require(tenantId, appId, triggerId);
        String payload = input == null || input.isBlank() ? entity.getInput() : input;
        return execute(entity, payload == null ? "" : payload);
    }

    /** 公开 Webhook：凭 token 触发，不需要登录态。 */
    public WorkflowRunView runByToken(String token, String input) {
        WorkflowTriggerEntity entity = triggerRepository.findByToken(token)
                .filter(item -> item.isEnabled() && "WEBHOOK".equals(item.getType()))
                .orElseThrow(() -> ApiException.notFound("Webhook 不存在或已停用"));
        String payload = input == null || input.isBlank() ? entity.getInput() : input;
        return execute(entity, payload == null ? "" : payload);
    }

    /** 每分钟扫描一次定时触发器。 */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void runDue() {
        Instant now = Instant.now();
        for (WorkflowTriggerEntity entity : triggerRepository.findByEnabledTrue()) {
            if (!"SCHEDULE".equals(entity.getType()) || entity.getIntervalMinutes() == null) {
                continue;
            }
            if (entity.getLastRunAt() != null
                    && entity.getLastRunAt().plusSeconds(60L * entity.getIntervalMinutes()).isAfter(now)) {
                continue;
            }
            try {
                execute(entity, entity.getInput() == null ? "" : entity.getInput());
            } catch (Exception ex) {
                log.warn("scheduled workflow trigger failed id={}", entity.getId(), ex);
            }
        }
    }

    private WorkflowRunView execute(WorkflowTriggerEntity entity, String input) {
        try {
            WorkflowRunView run = workflowEngine.run(entity.getTenantId(), entity.getAppId(), input);
            entity.setLastRunAt(Instant.now());
            entity.setLastStatus(run.status());
            entity.setLastError(run.error());
            entity.setUpdatedAt(Instant.now());
            triggerRepository.save(entity);
            return run;
        } catch (RuntimeException ex) {
            entity.setLastRunAt(Instant.now());
            entity.setLastStatus("FAILED");
            entity.setLastError(ex.getMessage());
            entity.setUpdatedAt(Instant.now());
            triggerRepository.save(entity);
            throw ex;
        }
    }

    private void requireWorkflow(String tenantId, String appId) {
        var app = appService.require(tenantId, appId);
        if (!"WORKFLOW".equals(app.getType())) {
            throw ApiException.validation("该应用不是工作流类型");
        }
    }

    private WorkflowTriggerEntity require(String tenantId, String appId, String triggerId) {
        return triggerRepository.findById(triggerId)
                .filter(item -> item.getTenantId().equals(tenantId) && item.getAppId().equals(appId))
                .orElseThrow(() -> ApiException.notFound("触发器不存在"));
    }

    private static String normalizeType(String type) {
        String value = type == null ? "" : type.strip().toUpperCase(Locale.ROOT);
        if (!"SCHEDULE".equals(value) && !"WEBHOOK".equals(value)) {
            throw ApiException.validation("触发器类型只能是 SCHEDULE 或 WEBHOOK");
        }
        return value;
    }

    private static String randomToken() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static WorkflowTriggerView toView(WorkflowTriggerEntity entity) {
        return new WorkflowTriggerView(entity.getId(), entity.getAppId(), entity.getType(), entity.getName(),
                entity.getIntervalMinutes(), entity.getToken(), entity.getInput(), entity.isEnabled(),
                entity.getLastRunAt(), entity.getLastStatus(), entity.getLastError(), entity.getCreatedAt());
    }
}
