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
 * 标注纠错：记录人工对分块内容的修正，确认后回流到分块并重建向量。
 */
@Entity
@Table(name = "oneai_kb_annotation",
        indexes = @Index(name = "idx_kb_annotation_kb", columnList = "tenant_id,kb_id"))
@Getter
@Setter
@NoArgsConstructor
public class KbAnnotationEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "kb_id", nullable = false, length = 36)
    private String kbId;

    @Column(name = "document_id", nullable = false, length = 36)
    private String documentId;

    @Column(name = "chunk_id", nullable = false, length = 36)
    private String chunkId;

    /** 触发纠错的问题，用于生成问答对。 */
    @Column(length = 1000)
    private String question;

    @Lob
    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String correction;

    @Column(length = 512)
    private String note;

    /** PENDING / APPLIED / REJECTED。 */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "created_by", length = 36)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "applied_at")
    private Instant appliedAt;
}
