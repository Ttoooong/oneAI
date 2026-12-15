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
 * 模型供应商：一次接入配置（协议 + 端点 + 加密凭据）。
 *
 * <p>凭据只存 AES-GCM 密文，任何查询接口都不返回明文。
 */
@Entity
@Table(name = "oneai_model_provider",
        indexes = @Index(name = "idx_provider_tenant", columnList = "tenant_id"))
@Getter
@Setter
@NoArgsConstructor
public class ModelProviderEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(nullable = false, length = 64)
    private String name;

    /** openai / minimax / spring-ai / fake */
    @Column(nullable = false, length = 32)
    private String protocol;

    @Column(name = "base_url", length = 512)
    private String baseUrl;

    @Column(name = "credential_cipher", length = 2048)
    private String credentialCipher;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
