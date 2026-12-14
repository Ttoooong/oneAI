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
 * 应用。{@code type}: CHAT / WORKFLOW / AGENT。
 *
 * <p>{@code config} 保存应用自己的 JSON 配置（模型、提示词、绑定的知识库、工作流画布等），
 * 不同应用类型结构不同，因此以文本存储、由业务层解析。
 */
@Entity
@Table(name = "oneai_app",
        indexes = @Index(name = "idx_app_tenant", columnList = "tenant_id,type"))
@Getter
@Setter
@NoArgsConstructor
public class AppEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false, length = 16)
    private String type;

    @Column(length = 512)
    private String description;

    @Column(length = 16)
    private String icon;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String config;

    @Column(nullable = false)
    private boolean published;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
