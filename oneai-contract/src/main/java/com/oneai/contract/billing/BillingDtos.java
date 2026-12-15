package com.oneai.contract.billing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 账单契约：按模型与按天的成本汇总。
 */
public final class BillingDtos {

    public record ModelBill(String model, int promptTokens, int completionTokens, int requests,
                            BigDecimal cost) {
    }

    public record DailyBill(String date, int tokens, int requests, BigDecimal cost) {
    }

    public record BillingSummary(Instant since, BigDecimal totalCost, int totalTokens, int requests,
                                 int estimatedCount, List<ModelBill> byModel,
                                 List<DailyBill> byDay) {
    }

    private BillingDtos() {
    }
}
