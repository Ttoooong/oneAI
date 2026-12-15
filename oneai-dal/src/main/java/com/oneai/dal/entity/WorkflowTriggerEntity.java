package com.oneai.dal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 工作流触发器。{@code type}: CRON（服务端定时）/ WEBHOOK（公开 token 地址）。
 */
@Entity
@Table(name = "oneai_workflow_trigger",
        indexes = @Index(name = "idx_trigger_app", columnList = "tenant_id,app_id"))
@Getter
@Setter
@NoArgsConstructor
public class WorkflowTriggerEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "app_id", nullable = false, length = 36)
    private String appId;

    @Column(nullable = false, length = 16)
    private String type;

    /** 五段式 cron（分 时 日 月 周），仅 CRON 触发器使用。 */
    @Column(length = 64)
    private String cron;

    @Column(nullable = false, unique = true, length = 64)
    private String token;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String input;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "last_run_at")
    private Instant lastRunAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
