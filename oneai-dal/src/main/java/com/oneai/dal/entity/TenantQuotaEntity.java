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
 * 租户配额。未配置时使用服务端默认值；月 token / 月请求数超限返回 429，
 * {@code rpm} 通过滑动分钟窗口限制突发流量。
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

    @Column(name = "monthly_tokens", nullable = false)
    private int monthlyTokens;

    @Column(name = "monthly_requests", nullable = false)
    private int monthlyRequests;

    @Column(nullable = false)
    private int rpm;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
