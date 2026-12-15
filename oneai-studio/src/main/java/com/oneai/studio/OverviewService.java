package com.oneai.studio;

import com.oneai.contract.kb.KbDtos.KbView;
import com.oneai.contract.studio.StudioDtos.AppView;
import com.oneai.contract.studio.StudioDtos.OverviewView;
import com.oneai.contract.usage.UsageDtos.UsageSummary;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.AppRepository;
import com.oneai.dal.repo.ChatSessionRepository;
import com.oneai.dal.repo.McpServerRepository;
import com.oneai.dal.repo.SkillRepository;
import com.oneai.dal.repo.UsageRecordRepository;
import com.oneai.dal.repo.WorkflowRunRepository;
import com.oneai.kb.KbService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作台概览：把各平台的资源规模与近 7 天用量汇总到一屏。
 */
@Service
public class OverviewService {

    private static final int RECENT_APP_LIMIT = 6;

    private final AppRepository appRepository;
    private final AppService appService;
    private final KbService kbService;
    private final ChatSessionRepository chatSessionRepository;
    private final McpServerRepository mcpServerRepository;
    private final SkillRepository skillRepository;
    private final WorkflowRunRepository workflowRunRepository;
    private final UsageRecordRepository usageRecordRepository;

    public OverviewService(AppRepository appRepository, AppService appService, KbService kbService,
                           ChatSessionRepository chatSessionRepository,
                           McpServerRepository mcpServerRepository, SkillRepository skillRepository,
                           WorkflowRunRepository workflowRunRepository,
                           UsageRecordRepository usageRecordRepository) {
        this.appRepository = appRepository;
        this.appService = appService;
        this.kbService = kbService;
        this.chatSessionRepository = chatSessionRepository;
        this.mcpServerRepository = mcpServerRepository;
        this.skillRepository = skillRepository;
        this.workflowRunRepository = workflowRunRepository;
        this.usageRecordRepository = usageRecordRepository;
    }

    @Transactional(readOnly = true)
    public OverviewView overview(String tenantId) {
        List<KbView> knowledgeBases = kbService.list(tenantId);
        long documents = knowledgeBases.stream().mapToLong(KbView::documentCount).sum();

        List<AppView> recent = appRepository.findByTenantIdOrderByUpdatedAtDesc(tenantId).stream()
                .limit(RECENT_APP_LIMIT)
                .map(appService::toView)
                .toList();

        return new OverviewView(
                knowledgeBases.size(),
                documents,
                appRepository.countByTenantId(tenantId),
                chatSessionRepository.countByTenantId(tenantId),
                appRepository.countByTenantIdAndType(tenantId, "WORKFLOW"),
                appRepository.countByTenantIdAndType(tenantId, "AGENT"),
                mcpServerRepository.countByTenantId(tenantId),
                skillRepository.countByTenantId(tenantId),
                workflowRunRepository.countByTenantId(tenantId),
                summarize(tenantId),
                recent);
    }

    private UsageSummary summarize(String tenantId) {
        Instant since = Instant.now().minus(7, ChronoUnit.DAYS);
        List<UsageRecordEntity> records =
                usageRecordRepository.findByTenantIdAndCreatedAtAfterOrderByCreatedAtDesc(tenantId, since);
        int prompt = 0;
        int completion = 0;
        int estimated = 0;
        java.math.BigDecimal cost = java.math.BigDecimal.ZERO;
        for (UsageRecordEntity record : records) {
            prompt += record.getPromptTokens();
            completion += record.getCompletionTokens();
            if (record.isEstimated()) {
                estimated++;
            }
            cost = cost.add(record.getCost() == null ? java.math.BigDecimal.ZERO : record.getCost());
        }
        return new UsageSummary(prompt, completion, prompt + completion, records.size(), since,
                cost, estimated);
    }
}
