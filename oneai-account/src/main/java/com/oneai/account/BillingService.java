package com.oneai.account;

import com.oneai.contract.billing.BillingDtos.BillingSummary;
import com.oneai.contract.billing.BillingDtos.DailyBill;
import com.oneai.contract.billing.BillingDtos.ModelBill;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.UsageRecordRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账单汇总：按模型与自然日聚合 token 与成本。
 *
 * <p>只做计量与成本，不涉及真实资金结算；币种由部署配置的模型价格决定。
 */
@Service
public class BillingService {

    private static final int DEFAULT_WINDOW_DAYS = 30;
    private static final int MAX_WINDOW_DAYS = 365;

    private final UsageRecordRepository usageRepository;

    public BillingService(UsageRecordRepository usageRepository) {
        this.usageRepository = usageRepository;
    }

    @Transactional(readOnly = true)
    public BillingSummary summary(String tenantId, Integer windowDays) {
        int days = windowDays == null || windowDays <= 0
                ? DEFAULT_WINDOW_DAYS : Math.min(windowDays, MAX_WINDOW_DAYS);
        Instant since = Instant.now().minus(days, ChronoUnit.DAYS);
        List<UsageRecordEntity> records =
                usageRepository.findByTenantIdAndCreatedAtAfterOrderByCreatedAtDesc(tenantId, since);

        BigDecimal totalCost = BigDecimal.ZERO;
        int totalTokens = 0;
        int estimatedCount = 0;

        Map<String, ModelAccumulator> byModel = new LinkedHashMap<>();
        Map<String, DailyAccumulator> byDay = new LinkedHashMap<>();

        for (UsageRecordEntity record : records) {
            int tokens = record.getPromptTokens() + record.getCompletionTokens();
            BigDecimal cost = record.getCost() == null ? BigDecimal.ZERO : record.getCost();
            totalCost = totalCost.add(cost);
            totalTokens += tokens;
            if (record.isEstimated()) {
                estimatedCount++;
            }
            byModel.computeIfAbsent(record.getModel(), ignored -> new ModelAccumulator())
                    .add(record.getPromptTokens(), record.getCompletionTokens(), cost);
            String date = record.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate().toString();
            byDay.computeIfAbsent(date, ignored -> new DailyAccumulator()).add(tokens, cost);
        }

        List<ModelBill> modelBills = new ArrayList<>();
        byModel.entrySet().stream()
                .sorted((left, right) -> right.getValue().cost.compareTo(left.getValue().cost))
                .forEach(entry -> modelBills.add(new ModelBill(entry.getKey(),
                        entry.getValue().promptTokens, entry.getValue().completionTokens,
                        entry.getValue().requests, entry.getValue().cost)));

        List<DailyBill> dailyBills = new ArrayList<>();
        byDay.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(entry -> dailyBills.add(new DailyBill(entry.getKey(),
                        entry.getValue().tokens, entry.getValue().requests, entry.getValue().cost)));

        return new BillingSummary(since, totalCost, totalTokens, records.size(), estimatedCount,
                modelBills, dailyBills);
    }

    private static final class ModelAccumulator {
        private int promptTokens;
        private int completionTokens;
        private int requests;
        private BigDecimal cost = BigDecimal.ZERO;

        private void add(int prompt, int completion, BigDecimal recordCost) {
            this.promptTokens += prompt;
            this.completionTokens += completion;
            this.requests++;
            this.cost = this.cost.add(recordCost);
        }
    }

    private static final class DailyAccumulator {
        private int tokens;
        private int requests;
        private BigDecimal cost = BigDecimal.ZERO;

        private void add(int recordTokens, BigDecimal recordCost) {
            this.tokens += recordTokens;
            this.requests++;
            this.cost = this.cost.add(recordCost);
        }
    }
}
