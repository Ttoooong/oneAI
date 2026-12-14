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
 * 知识库。
 */
@Entity
@Table(name = "oneai_knowledge_base",
        indexes = @Index(name = "idx_kb_tenant", columnList = "tenant_id"))
@Getter
@Setter
@NoArgsConstructor
public class KnowledgeBaseEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(nullable = false, length = 64)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "embedding_model", nullable = false, length = 64)
    private String embeddingModel;

    @Column(name = "embedding_dim", nullable = false)
    private int embeddingDim;

    @Column(nullable = false, length = 16)
    private String status;

    /** DATASET 普通知识库 / FOLDER 目录。 */
    @Column(nullable = false, length = 16)
    private String type;

    @Column(name = "parent_id", length = 36)
    private String parentId;

    /** 分块、训练、检索等配置，JSON 文本。 */
    @Lob
    @Column(columnDefinition = "TEXT")
    private String settings;

    @Column(length = 512)
    private String tags;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
