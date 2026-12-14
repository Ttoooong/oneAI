package com.oneai.contract.usage;

import java.time.Instant;
import java.util.List;

/**
 * 用量统计契约。
 */
public final class UsageDtos {

    public record UsageSummary(int promptTokens, int completionTokens, int totalTokens,
                               int requestCount, Instant since) {
    }

    public record UsageItem(String id, String kind, String model, int promptTokens,
                            int completionTokens, Instant createdAt) {
    }

    public record UsageResponse(UsageSummary summary, List<UsageItem> items) {
    }

    private UsageDtos() {
    }
}
