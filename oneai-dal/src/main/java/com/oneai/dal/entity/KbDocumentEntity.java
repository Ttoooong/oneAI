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
 * 知识库文档。{@code status}: PENDING / PROCESSING / READY / FAILED。
 */
@Entity
@Table(name = "oneai_kb_document",
        indexes = @Index(name = "idx_kb_document_kb", columnList = "tenant_id,kb_id"))
@Getter
@Setter
@NoArgsConstructor
public class KbDocumentEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "kb_id", nullable = false, length = 36)
    private String kbId;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(name = "source_type", nullable = false, length = 16)
    private String sourceType;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "char_count", nullable = false)
    private int charCount;

    @Column(name = "chunk_count", nullable = false)
    private int chunkCount;

    @Column(name = "file_id", length = 36)
    private String fileId;

    /** FILE 上传文件 / TEXT 手工文本 / LINK 网页链接 / WEBSITE 站点抓取。 */
    @Column(nullable = false, length = 16)
    private String type;

    @Column(name = "folder_id", length = 36)
    private String folderId;

    @Column(length = 512)
    private String tags;

    @Column(name = "error_message", length = 1024)
    private String errorMessage;

    /** 入库时的原文，用于重新训练与分块重建。 */
    @Lob
    @Column(name = "raw_content", columnDefinition = "MEDIUMTEXT")
    private String rawContent;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
