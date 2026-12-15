package com.oneai.contract.tenant;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;

/**
 * 工作空间域契约：邀请、成员可切换的工作空间、租户配额与指标。
 */
public final class TenantDtos {

    private TenantDtos() {
    }

    public record InviteView(
            String id,
            String token,
            String tenantId,
            String tenantName,
            String email,
            String role,
            String status,
            Instant expiresAt,
            Instant createdAt) {
    }

    public record CreateInviteRequest(
            @Email String email,
            String role,
            Integer expireDays) {
    }

    public record InvitePreviewView(String tenantName, String email, String role, String status,
                                    Instant expiresAt) {
    }

    public record WorkspaceView(String id, String name, String slug, String role, boolean current) {
    }

    public record QuotaView(
            int monthlyTokens,
            long usedTokens,
            int monthlyRequests,
            long usedRequests,
            int rpm,
            int usedRpm,
            int windowMinutes) {
    }

    public record UpdateQuotaRequest(Integer monthlyTokens, Integer monthlyRequests, Integer rpm) {
    }

    public record MetricsView(
            long apps,
            long chats,
            long workflowRuns,
            long failedRuns,
            long documents,
            long chunks,
            long tokensThisMonth,
            long requestsThisMonth,
            List<Point> daily) {
    }

    public record Point(String date, long requests, long tokens) {
    }

    public record MemberView(String id, String userId, String email, String displayName, String role,
                             Instant createdAt) {
    }

    public record ChangeRoleRequest(@NotBlank String role) {
    }
}
