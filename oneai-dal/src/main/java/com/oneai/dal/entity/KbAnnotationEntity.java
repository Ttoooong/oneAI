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
 * 人工标注纠错。{@code status}: PENDING / APPLIED。
 * 应用后把修正答案写回对应分块并重算向量，形成"纠错 → 回流 → 下次检索生效"的闭环。
 */
@Entity
@Table(name = "oneai_kb_annotation",
        indexes = @Index(name = "idx_annotation_kb", columnList = "tenant_id,kb_id,created_at"))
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

    @Column(name = "document_id", length = 36)
    private String documentId;

    @Column(name = "chunk_id", length = 36)
    private String chunkId;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String question;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String originalAnswer;

    @Lob
    @Column(name = "corrected_answer", nullable = false, columnDefinition = "MEDIUMTEXT")
    private String correctedAnswer;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "created_by", length = 36)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
