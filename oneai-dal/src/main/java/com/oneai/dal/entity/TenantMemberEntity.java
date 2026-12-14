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
 * 租户成员关系与角色（OWNER / ADMIN / MEMBER）。
 */
@Entity
@Table(name = "oneai_tenant_member",
        uniqueConstraints = @UniqueConstraint(name = "uk_tenant_member", columnNames = {"tenant_id", "user_id"}),
        indexes = @Index(name = "idx_tenant_member_user", columnList = "user_id"))
@Getter
@Setter
@NoArgsConstructor
public class TenantMemberEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "user_id", nullable = false, length = 36)
    private String userId;

    @Column(nullable = false, length = 16)
    private String role;

    @Column(nullable = false)
    private Instant createdAt;
}
