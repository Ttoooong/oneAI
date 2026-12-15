package com.oneai.account;

import com.oneai.contract.tenant.TenantDtos.MetricsOverviewView;
import com.oneai.contract.tenant.TenantDtos.ModelUsageView;
import com.oneai.dal.repo.UsageRecordRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 指标面板数据：今日/本月请求与 Token，以及按模型聚合的用量。
 */
@Service
public class MetricsService {

    private static final int TOP_MODELS = 8;

    private final UsageRecordRepository usageRepository;
    private final QuotaService quotaService;

    public MetricsService(UsageRecordRepository usageRepository, QuotaService quotaService) {
        this.usageRepository = usageRepository;
        this.quotaService = quotaService;
    }

    @Transactional(readOnly = true)
    public MetricsOverviewView overview(String tenantId) {
        Instant today = QuotaService.todayStart();
        Instant month = QuotaService.monthStart();
        List<ModelUsageView> models = new ArrayList<>();
        for (Object[] row : usageRepository.aggregateByModel(tenantId, today)) {
            if (models.size() >= TOP_MODELS) {
                break;
            }
            models.add(new ModelUsageView(String.valueOf(row[0]), ((Number) row[1]).longValue(),
                    ((Number) row[2]).longValue()));
        }
        return new MetricsOverviewView(
                usageRepository.countByTenantIdAndCreatedAtAfter(tenantId, today),
                usageRepository.sumTokensSince(tenantId, today),
                usageRepository.countByTenantIdAndCreatedAtAfter(tenantId, month),
                usageRepository.sumTokensSince(tenantId, month),
                models,
                quotaService.view(tenantId));
    }
}
