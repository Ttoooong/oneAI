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
 * 模型路由：对外别名 → 一组模型目标（优先级 / 权重）。
 *
 * <p>网关按 alias 解析路由，失败时沿目标链降级；目标以 JSON 存储，避免额外的关联表。
 */
@Entity
@Table(name = "oneai_model_route",
        indexes = {
                @Index(name = "idx_route_tenant", columnList = "tenant_id"),
                @Index(name = "idx_route_alias", columnList = "tenant_id,alias")
        })
@Getter
@Setter
@NoArgsConstructor
public class ModelRouteEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(nullable = false, length = 64)
    private String alias;

    /** PRIORITY：按优先级依次降级；WEIGHTED：按权重排序后降级 */
    @Column(nullable = false, length = 16)
    private String strategy;

    /** [{"modelId":"...","priority":1,"weight":100}] */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String targets;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
