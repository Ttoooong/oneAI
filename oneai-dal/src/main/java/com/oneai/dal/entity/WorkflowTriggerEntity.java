package com.oneai.dal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 工作流触发器：定时任务或 Webhook。token 用于公开 Webhook 地址。
 */
@Entity
@Table(name = "oneai_workflow_trigger",
        uniqueConstraints = @UniqueConstraint(name = "uk_workflow_trigger_token", columnNames = "token"),
        indexes = @Index(name = "idx_workflow_trigger_app", columnList = "tenant_id,app_id"))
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

    /** SCHEDULE / WEBHOOK。 */
    @Column(nullable = false, length = 16)
    private String type;

    @Column(length = 128)
    private String name;

    /** 定时任务的间隔，单位分钟。 */
    @Column(name = "interval_minutes")
    private Integer intervalMinutes;

    @Column(nullable = false, length = 64)
    private String token;

    /** 触发时传给工作流的默认输入。 */
    @Column(length = 4000)
    private String input;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "last_run_at")
    private Instant lastRunAt;

    @Column(name = "last_status", length = 16)
    private String lastStatus;

    @Column(name = "last_error", length = 1024)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
