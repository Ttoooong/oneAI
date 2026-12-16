package com.oneai.dal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 模型定义：供应商下的具体模型与价格。
 *
 * <p>价格按「每百万 token」计价，币种由部署配置决定（默认人民币分/百万 token 语义由调用方解释）。
 */
@Entity
@Table(name = "oneai_model_definition",
        indexes = {
                @Index(name = "idx_definition_tenant", columnList = "tenant_id"),
                @Index(name = "idx_definition_provider", columnList = "provider_id")
        })
@Getter
@Setter
@NoArgsConstructor
public class ModelDefinitionEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "provider_id", nullable = false, length = 36)
    private String providerId;

    /** 上游真实模型名，例如 gpt-4o-mini */
    @Column(name = "model_key", nullable = false, length = 128)
    private String modelKey;

    @Column(name = "display_name", length = 128)
    private String displayName;

    /** CHAT / EMBEDDING */
    @Column(nullable = false, length = 16)
    private String capability;

    @Column(name = "context_window", nullable = false)
    private int contextWindow;

    @Column(name = "input_price_per_million", precision = 18, scale = 6)
    private BigDecimal inputPricePerMillion;

    @Column(name = "output_price_per_million", precision = 18, scale = 6)
    private BigDecimal outputPricePerMillion;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
