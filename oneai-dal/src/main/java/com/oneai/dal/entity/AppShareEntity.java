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
 * 应用发布分享。一个应用可以创建多条分享，分别用于不同渠道。
 *
 * <p>{@code token} 是分享链接里的随机标识，{@code passwordHash} 为空表示免密访问；
 * 停用或过期后公开接口统一返回 404，不暴露应用是否存在。
 */
@Entity
@Table(name = "oneai_app_share",
        indexes = {
                @Index(name = "idx_share_tenant_app", columnList = "tenant_id,app_id"),
                @Index(name = "idx_share_token", columnList = "token", unique = true)
        })
@Getter
@Setter
@NoArgsConstructor
public class AppShareEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "app_id", nullable = false, length = 36)
    private String appId;

    @Column(nullable = false, unique = true, length = 64)
    private String token;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "password_hash", length = 256)
    private String passwordHash;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "access_count", nullable = false)
    private long accessCount;

    @Column(name = "last_access_at")
    private Instant lastAccessAt;

    @Column(name = "created_by", length = 36)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
