package com.oneai.dal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 工具级配额策略：按 TOOL / SKILL 维度限制每分钟调用次数。
 *
 * <p>{@code target} 为具体工具名或技能名，{@code "*"} 表示该维度的默认策略。
 */
@Entity
@Table(name = "oneai_quota_policy",
        indexes = @Index(name = "idx_quota_tenant", columnList = "tenant_id"))
@Getter
@Setter
@NoArgsConstructor
public class QuotaPolicyEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    /** TOOL / SKILL */
    @Column(nullable = false, length = 16)
    private String scope;

    @Column(nullable = false, length = 128)
    private String target;

    @Column(name = "limit_per_minute", nullable = false)
    private int limitPerMinute;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
