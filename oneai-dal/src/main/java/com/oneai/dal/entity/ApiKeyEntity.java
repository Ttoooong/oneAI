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
 * 开放 API Key。仅存哈希，明文只在创建响应中返回一次。
 */
@Entity
@Table(name = "oneai_api_key", indexes = @Index(name = "idx_api_key_tenant", columnList = "tenant_id"))
@Getter
@Setter
@NoArgsConstructor
public class ApiKeyEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(nullable = false, length = 64)
    private String name;

    @Column(name = "key_prefix", nullable = false, length = 16)
    private String keyPrefix;

    @Column(name = "key_hash", nullable = false, unique = true, length = 64)
    private String keyHash;

    /** 逗号分隔的作用域；为空表示不限制。 */
    @Column(length = 128)
    private String scopes;

    @Column(name = "expires_at")
    private Instant expiresAt;

    /** 兼容历史数据：null 视为启用。 */
    @Column
    private Boolean enabled;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;
}
