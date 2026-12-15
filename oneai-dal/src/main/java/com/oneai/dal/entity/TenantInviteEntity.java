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
 * 工作空间邀请链接。{@code email} 为空表示不限邮箱的通用链接。
 * {@code status}: PENDING / ACCEPTED / REVOKED。
 */
@Entity
@Table(name = "oneai_tenant_invite",
        indexes = @Index(name = "idx_invite_tenant", columnList = "tenant_id,created_at"))
@Getter
@Setter
@NoArgsConstructor
public class TenantInviteEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(length = 128)
    private String email;

    @Column(nullable = false, length = 16)
    private String role;

    @Column(nullable = false, unique = true, length = 64)
    private String token;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "created_by", length = 36)
    private String createdBy;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
