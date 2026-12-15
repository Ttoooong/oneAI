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
 * 网页同步数据源。按 {@code intervalMinutes} 周期抓取，
 * 内容摘要未变化时跳过训练，实现增量同步。
 */
@Entity
@Table(name = "oneai_kb_web_source",
        indexes = @Index(name = "idx_web_source_kb", columnList = "tenant_id,kb_id"))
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

    @Column(name = "interval_minutes", nullable = false)
    private int intervalMinutes;

    @Column(nullable = false)
    private boolean enabled;

    /** SUCCESS / SKIPPED / FAILED。 */
    @Column(name = "last_status", length = 16)
    private String lastStatus;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    /** 抓取正文的 SHA-256，用于判断内容是否变化。 */
    @Column(name = "last_hash", length = 64)
    private String lastHash;

    @Column(name = "document_id", length = 36)
    private String documentId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
