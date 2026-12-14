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
 * 用量记录，用于计费与配额统计。
 */
@Entity
@Table(name = "oneai_usage_record",
        indexes = @Index(name = "idx_usage_tenant_time", columnList = "tenant_id,created_at"))
@Getter
@Setter
@NoArgsConstructor
public class UsageRecordEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "user_id", length = 36)
    private String userId;

    /** CHAT / EMBEDDING */
    @Column(nullable = false, length = 16)
    private String kind;

    @Column(nullable = false, length = 64)
    private String model;

    @Column(name = "prompt_tokens", nullable = false)
    private int promptTokens;

    @Column(name = "completion_tokens", nullable = false)
    private int completionTokens;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
