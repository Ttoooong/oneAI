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
 * 知识库训练任务。文档入库/重训改为排队执行，避免长耗时请求阻塞调用方。
 */
@Entity
@Table(name = "oneai_kb_training_job",
        indexes = @Index(name = "idx_training_job_kb", columnList = "tenant_id,kb_id,created_at"))
@Getter
@Setter
@NoArgsConstructor
public class KbTrainingJobEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "kb_id", nullable = false, length = 36)
    private String kbId;

    @Column(name = "document_id", nullable = false, length = 36)
    private String documentId;

    /** QUEUED / RUNNING / SUCCESS / FAILED。 */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(nullable = false)
    private int progress;

    @Column(length = 1024)
    private String message;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;
}
