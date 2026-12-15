package com.oneai.contract.usage;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 用量统计契约。
 *
 * <p>{@code totalCost} 为按模型价格换算的成本；{@code estimatedCount} 表示其中由本地估算 token 的请求数。
 */
public final class UsageDtos {

    public record UsageSummary(int promptTokens, int completionTokens, int totalTokens,
                               int requestCount, Instant since, BigDecimal totalCost,
                               int estimatedCount) {
    }

    public record UsageItem(String id, String kind, String model, int promptTokens,
                            int completionTokens, BigDecimal cost, boolean estimated,
                            String requestId, Instant createdAt) {
    }

    public record UsageResponse(UsageSummary summary, List<UsageItem> items) {
    }

    private UsageDtos() {
    }
}
