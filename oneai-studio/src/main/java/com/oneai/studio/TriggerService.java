package com.oneai.studio;

import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.StudioDtos.CreateTriggerRequest;
import com.oneai.contract.studio.StudioDtos.TriggerView;
import com.oneai.contract.studio.StudioDtos.WorkflowRunView;
import com.oneai.dal.entity.AppEntity;
import com.oneai.dal.entity.WorkflowTriggerEntity;
import com.oneai.dal.repo.WorkflowTriggerRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作流触发器：定时（cron）与公开 Webhook 地址。
 *
 * <p>调度采用"轮询 + 计算下次执行时间"的方式：每 30 秒检查一次，
 * 上次执行时间之后的下一个触发点已到达就运行。这样服务重启不会丢触发，也不会重复执行。
 */
@Service
public class TriggerService {

    private static final Logger log = LoggerFactory.getLogger(TriggerService.class);
    private static final String ALPHABET =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int TOKEN_LENGTH = 32;

    private final WorkflowTriggerRepository triggerRepository;
    private final AppService appService;
    private final WorkflowEngine workflowEngine;
    private final SecureRandom random = new SecureRandom();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        AtomicInteger counter = new AtomicInteger();
        Thread thread = new Thread(runnable, "workflow-trigger-" + counter.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });

    public TriggerService(WorkflowTriggerRepository triggerRepository, AppService appService,
                          WorkflowEngine workflowEngine) {
        this.triggerRepository = triggerRepository;
        this.appService = appService;
        this.workflowEngine = workflowEngine;
    }

    @Transactional(readOnly = true)
    public List<TriggerView> list(String tenantId, String appId) {
        appService.require(tenantId, appId);
        return triggerRepository.findByTenantIdAndAppIdOrderByCreatedAtDesc(tenantId, appId).stream()
                .map(TriggerService::toView)
                .toList();
    }

    @Transactional
    public TriggerView create(String tenantId, String appId, CreateTriggerRequest request) {
        AppEntity app = appService.require(tenantId, appId);
        if (!"WORKFLOW".equals(app.getType())) {
            throw ApiException.validation("只有工作流应用可以配置触发器");
        }
        String type = request.type().strip().toUpperCase();
        if (!"CRON".equals(type) && !"WEBHOOK".equals(type)) {
            throw ApiException.validation("触发器类型只能是 CRON 或 WEBHOOK");
        }
        if ("CRON".equals(type)) {
            if (request.cron() == null || request.cron().isBlank()) {
                throw ApiException.validation("定时触发器需要填写 cron 表达式");
            }
            try {
                CronExpression.parse(request.cron().strip());
            } catch (IllegalArgumentException ex) {
                throw ApiException.validation("cron 表达式不合法：" + ex.getMessage());
            }
        }
        WorkflowTriggerEntity entity = new WorkflowTriggerEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setAppId(appId);
        entity.setType(type);
        entity.setCron("CRON".equals(type) ? request.cron().strip() : null);
        entity.setToken(randomToken());
        entity.setInput(request.input());
        entity.setEnabled(request.enabled() == null || request.enabled());
        entity.setCreatedAt(Instant.now());
        triggerRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public TriggerView setEnabled(String tenantId, String triggerId, boolean enabled) {
        WorkflowTriggerEntity entity = require(tenantId, triggerId);
        entity.setEnabled(enabled);
        triggerRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public void delete(String tenantId, String triggerId) {
        triggerRepository.delete(require(tenantId, triggerId));
    }

    /** 公开 Webhook：鉴权只依赖不可猜测的 token。 */
    @Transactional
    public WorkflowRunView handleWebhook(String token, String body) {
        WorkflowTriggerEntity entity = triggerRepository.findByToken(token)
                .orElseThrow(() -> ApiException.notFound("Webhook 不存在"));
        if (!entity.isEnabled()) {
            throw ApiException.forbidden("Webhook 已停用");
        }
        String input = body == null || body.isBlank() ? entity.getInput() : body;
        entity.setLastRunAt(Instant.now());
        triggerRepository.save(entity);
        return workflowEngine.run(entity.getTenantId(), entity.getAppId(), input);
    }

    @Scheduled(fixedDelay = 30_000L, initialDelay = 20_000L)
    public void tick() {
        Instant now = Instant.now();
        for (WorkflowTriggerEntity trigger : triggerRepository.findByEnabledTrue()) {
            if (!"CRON".equals(trigger.getType()) || trigger.getCron() == null) {
                continue;
            }
            try {
                CronExpression expression = CronExpression.parse(trigger.getCron());
                Instant base = trigger.getLastRunAt() == null ? trigger.getCreatedAt() : trigger.getLastRunAt();
                Instant next = expression.next(base);
                if (next == null || next.isAfter(now)) {
                    continue;
                }
                trigger.setLastRunAt(now);
                triggerRepository.save(trigger);
                executor.execute(() -> {
                    try {
                        workflowEngine.run(trigger.getTenantId(), trigger.getAppId(),
                                trigger.getInput() == null ? "" : trigger.getInput());
                    } catch (Exception ex) {
                        log.warn("定时触发器执行失败 trigger={}", trigger.getId(), ex);
                    }
                });
            } catch (Exception ex) {
                log.warn("触发器调度失败 trigger={}", trigger.getId(), ex);
            }
        }
    }

    private WorkflowTriggerEntity require(String tenantId, String triggerId) {
        return triggerRepository.findByIdAndTenantId(triggerId, tenantId)
                .orElseThrow(() -> ApiException.notFound("触发器不存在"));
    }

    private String randomToken() {
        StringBuilder sb = new StringBuilder(TOKEN_LENGTH);
        for (int i = 0; i < TOKEN_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    private static TriggerView toView(WorkflowTriggerEntity entity) {
        String hookPath = "WEBHOOK".equals(entity.getType())
                ? "/api/v1/public/hooks/" + entity.getToken() : null;
        return new TriggerView(entity.getId(), entity.getAppId(), entity.getType(), entity.getCron(),
                entity.getToken(), hookPath, entity.getInput(), entity.isEnabled(),
                entity.getLastRunAt(), entity.getCreatedAt());
    }
}
