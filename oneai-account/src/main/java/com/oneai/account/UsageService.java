package com.oneai.account;

import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.UsageRecordRepository;
import com.oneai.contract.usage.UsageDtos.UsageItem;
import com.oneai.contract.usage.UsageDtos.UsageResponse;
import com.oneai.contract.usage.UsageDtos.UsageSummary;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用量统计服务。
 */
@Service
public class UsageService {

    private static final int DEFAULT_WINDOW_DAYS = 30;
    private static final int MAX_ITEMS = 200;

    private final UsageRecordRepository usageRepository;

    public UsageService(UsageRecordRepository usageRepository) {
        this.usageRepository = usageRepository;
    }

    @Transactional(readOnly = true)
    public UsageResponse summary(String tenantId, Integer windowDays) {
        int days = windowDays == null || windowDays <= 0 ? DEFAULT_WINDOW_DAYS : Math.min(windowDays, 365);
        Instant since = Instant.now().minus(days, ChronoUnit.DAYS);
        List<UsageRecordEntity> records =
                usageRepository.findByTenantIdAndCreatedAtAfterOrderByCreatedAtDesc(tenantId, since);

        int prompt = 0;
        int completion = 0;
        for (UsageRecordEntity record : records) {
            prompt += record.getPromptTokens();
            completion += record.getCompletionTokens();
        }
        UsageSummary summary = new UsageSummary(prompt, completion, prompt + completion,
                records.size(), since);

        List<UsageItem> items = records.stream()
                .limit(MAX_ITEMS)
                .map(record -> new UsageItem(record.getId(), record.getKind(), record.getModel(),
                        record.getPromptTokens(), record.getCompletionTokens(), record.getCreatedAt()))
                .toList();

        return new UsageResponse(summary, items);
    }
}
