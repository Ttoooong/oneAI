package com.oneai.dal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 租户套餐与配额。月 Token / 月请求数 / 每分钟请求数三个维度共同限流。
 */
@Entity
@Table(name = "oneai_tenant_quota")
@Getter
@Setter
@NoArgsConstructor
public class TenantQuotaEntity {

    @Id
    @Column(name = "tenant_id", length = 36)
    private String tenantId;

    /** FREE / PRO / TEAM。 */
    @Column(nullable = false, length = 16)
    private String plan;

    @Column(name = "monthly_tokens", nullable = false)
    private long monthlyTokens;

    @Column(name = "monthly_requests", nullable = false)
    private long monthlyRequests;

    @Column(name = "rate_limit_per_minute", nullable = false)
    private int rateLimitPerMinute;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
