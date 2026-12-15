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
 * 工作空间邀请链接。凭 token 注册或加入，可限定邮箱、角色与有效期。
 */
@Entity
@Table(name = "oneai_tenant_invite",
        uniqueConstraints = @UniqueConstraint(name = "uk_tenant_invite_token", columnNames = "token"),
        indexes = @Index(name = "idx_tenant_invite_tenant", columnList = "tenant_id"))
@Getter
@Setter
@NoArgsConstructor
public class TenantInviteEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    /** 为空表示不限定邮箱，任何拿到链接的人都可以加入。 */
    @Column(length = 128)
    private String email;

    @Column(nullable = false, length = 16)
    private String role;

    @Column(nullable = false, length = 64)
    private String token;

    @Column(name = "created_by", length = 36)
    private String createdBy;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "used_by", length = 36)
    private String usedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
