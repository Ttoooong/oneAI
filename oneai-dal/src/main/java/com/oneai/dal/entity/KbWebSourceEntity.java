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
 * 网页数据源。按周期抓取，内容哈希变化时才重建文档，实现增量同步。
 */
@Entity
@Table(name = "oneai_kb_web_source",
        indexes = @Index(name = "idx_kb_web_source_kb", columnList = "tenant_id,kb_id"))
@Getter
@Setter
@NoArgsConstructor
public class KbWebSourceEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "kb_id", nullable = false, length = 36)
    private String kbId;

    @Column(nullable = false, length = 1024)
    private String url;

    @Column(length = 256)
    private String name;

    /** 同步间隔，单位分钟，最小 5。 */
    @Column(name = "interval_minutes", nullable = false)
    private int intervalMinutes;

    /** 首次抓取后写入的文档 ID，后续同步更新同一文档。 */
    @Column(name = "document_id", length = 36)
    private String documentId;

    /** 正文哈希，用于判断是否需要重建。 */
    @Column(name = "last_hash", length = 64)
    private String lastHash;

    @Column(name = "last_status", length = 16)
    private String lastStatus;

    @Column(name = "last_error", length = 1024)
    private String lastError;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
