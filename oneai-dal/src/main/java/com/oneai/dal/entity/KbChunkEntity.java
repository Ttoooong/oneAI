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
 * 知识库分块。文本存 MySQL，向量存 Milvus，通过 {@code id} 关联。
 */
@Entity
@Table(name = "oneai_kb_chunk",
        indexes = {
                @Index(name = "idx_kb_chunk_kb", columnList = "tenant_id,kb_id"),
                @Index(name = "idx_kb_chunk_document", columnList = "tenant_id,document_id,seq_no")
        })
@Getter
@Setter
@NoArgsConstructor
public class KbChunkEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "kb_id", nullable = false, length = 36)
    private String kbId;

    @Column(name = "document_id", nullable = false, length = 36)
    private String documentId;

    @Column(name = "seq_no", nullable = false)
    private int seq;

    @Lob
    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String content;

    /** QA 训练模式下生成的问题；普通分块为空。 */
    @Lob
    @Column(columnDefinition = "TEXT")
    private String question;

    @Column(name = "token_count", nullable = false)
    private int tokenCount;

    /** 停用的分块不参与检索，便于人工清理噪声数据。 */
    @Column(nullable = false)
    private boolean enabled;

    /** PDF 等分页文档的页码，从 1 开始；非分页来源为空。 */
    @Column(name = "page_no")
    private Integer pageNo;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
