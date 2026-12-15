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
 * 工作流版本快照。发布时把应用当前画布完整保存，用于回滚与审计。
 */
@Entity
@Table(name = "oneai_workflow_version",
        indexes = @Index(name = "idx_workflow_version_app", columnList = "tenant_id,app_id,version"))
@Getter
@Setter
@NoArgsConstructor
public class WorkflowVersionEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "app_id", nullable = false, length = 36)
    private String appId;

    @Column(nullable = false)
    private int version;

    @Column(length = 200)
    private String note;

    @Lob
    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String config;

    @Column(name = "created_by", length = 36)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
