package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.tenant.TenantDtos.MetricsView;
import com.oneai.contract.tenant.TenantDtos.Point;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.AppRepository;
import com.oneai.dal.repo.ChatSessionRepository;
import com.oneai.dal.repo.KbChunkRepository;
import com.oneai.dal.repo.KbDocumentRepository;
import com.oneai.dal.repo.UsageRecordRepository;
import com.oneai.dal.repo.WorkflowRunRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 租户指标面板：资源规模、工作流成功率与本月用量趋势。
 */
@RestController
@RequestMapping("/api/v1/metrics")
public class MetricsController {

    private final AppRepository appRepository;
    private final ChatSessionRepository chatSessionRepository;
    private final WorkflowRunRepository workflowRunRepository;
    private final KbDocumentRepository documentRepository;
    private final KbChunkRepository chunkRepository;
    private final UsageRecordRepository usageRepository;

    public MetricsController(AppRepository appRepository, ChatSessionRepository chatSessionRepository,
                             WorkflowRunRepository workflowRunRepository,
                             KbDocumentRepository documentRepository, KbChunkRepository chunkRepository,
                             UsageRecordRepository usageRepository) {
        this.appRepository = appRepository;
        this.chatSessionRepository = chatSessionRepository;
        this.workflowRunRepository = workflowRunRepository;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.usageRepository = usageRepository;
    }

    @GetMapping("/overview")
    public ApiResult<MetricsView> overview(HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        Instant monthStart = ZonedDateTime.now(ZoneOffset.UTC)
                .withDayOfMonth(1).truncatedTo(ChronoUnit.DAYS).toInstant();
        List<UsageRecordEntity> records =
                usageRepository.findByTenantIdAndCreatedAtAfterOrderByCreatedAtDesc(tenantId, monthStart);

        long tokens = 0;
        Map<LocalDate, long[]> daily = new LinkedHashMap<>();
        for (UsageRecordEntity record : records) {
            long recordTokens = (long) record.getPromptTokens() + record.getCompletionTokens();
            tokens += recordTokens;
            LocalDate day = record.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate();
            long[] bucket = daily.computeIfAbsent(day, key -> new long[2]);
            bucket[0] += 1;
            bucket[1] += recordTokens;
        }
        List<Point> points = new ArrayList<>();
        daily.forEach((day, bucket) ->
                points.add(new Point(day.toString(), bucket[0], bucket[1])));

        MetricsView view = new MetricsView(
                appRepository.countByTenantId(tenantId),
                chatSessionRepository.countByTenantId(tenantId),
                workflowRunRepository.countByTenantId(tenantId),
                workflowRunRepository.countByTenantIdAndStatus(tenantId, "FAILED"),
                documentRepository.countByTenantId(tenantId),
                chunkRepository.countByTenantId(tenantId),
                tokens,
                records.size(),
                points);
        return ApiResult.ok(RequestIds.of(servletRequest), view);
    }
}
