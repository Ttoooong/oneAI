package com.oneai.contract.audit;

import java.time.Instant;
import java.util.List;

/**
 * 审计日志契约。
 */
public final class AuditDtos {

    public record AuditLogView(String id, String actorId, String action, String resource,
                               String resourceId, String requestId, String detail,
                               Instant createdAt) {
    }

    public record AuditLogResponse(List<AuditLogView> items) {
    }

    private AuditDtos() {
    }
}
