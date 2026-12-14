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
 * 工作流运行记录。{@code status}: RUNNING / SUCCESS / FAILED。
 *
 * <p>{@code steps} 保存每个节点的执行明细（JSON 数组），用于前端回放调试信息。
 */
@Entity
@Table(name = "oneai_workflow_run",
        indexes = @Index(name = "idx_workflow_run_app", columnList = "tenant_id,app_id,started_at"))
@Getter
@Setter
@NoArgsConstructor
public class WorkflowRunEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "app_id", nullable = false, length = 36)
    private String appId;

    @Column(nullable = false, length = 16)
    private String status;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String input;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String output;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String steps;

    @Column(length = 1024)
    private String error;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "duration_ms", nullable = false)
    private int durationMs;
}
