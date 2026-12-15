package com.oneai.contract.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * 套餐配额与指标面板契约。
 */
public final class TenantDtos {

    public record QuotaView(
            String plan,
            long monthlyTokens,
            long monthlyRequests,
            int rateLimitPerMinute,
            long usedTokens,
            long usedRequests,
            double tokenUsageRatio,
            double requestUsageRatio,
            Instant periodStart) {
    }

    public record UpdateQuotaRequest(
            @NotBlank @Size(max = 16) String plan,
            @Positive Long monthlyTokens,
            @Positive Long monthlyRequests,
            @Positive Integer rateLimitPerMinute) {
    }

    public record ModelUsageView(String model, long requests, long tokens) {
    }

    public record MetricsOverviewView(
            long requestsToday,
            long tokensToday,
            long requestsThisMonth,
            long tokensThisMonth,
            List<ModelUsageView> topModels,
            QuotaView quota) {
    }

    private TenantDtos() {
    }
}
