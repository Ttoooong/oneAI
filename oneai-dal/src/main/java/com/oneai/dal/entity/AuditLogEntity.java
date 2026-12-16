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
 * 审计日志：记录密钥、模型配置、网关调用等可追责操作。
 *
 * <p>详情列不写任何凭据明文；{@code request_id} 与响应头 {@code X-OneAI-Request-Id} 对齐。
 */
@Entity
@Table(name = "oneai_audit_log",
        indexes = {
                @Index(name = "idx_audit_tenant_time", columnList = "tenant_id,created_at"),
                @Index(name = "idx_audit_action", columnList = "tenant_id,action")
        })
@Getter
@Setter
@NoArgsConstructor
public class AuditLogEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "actor_id", length = 36)
    private String actorId;

    @Column(nullable = false, length = 64)
    private String action;

    @Column(nullable = false, length = 64)
    private String resource;

    @Column(name = "resource_id", length = 64)
    private String resourceId;

    @Column(name = "request_id", length = 64)
    private String requestId;

    @Column(columnDefinition = "TEXT")
    private String detail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
