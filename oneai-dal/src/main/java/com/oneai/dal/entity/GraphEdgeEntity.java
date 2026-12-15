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
 * 图谱关系边：source → target，type 为关系语义（IS_A / USES / CONTAINS 等）。
 */
@Entity
@Table(name = "oneai_graph_edge",
        indexes = {
                @Index(name = "idx_graph_edge_kb", columnList = "tenant_id,kb_id"),
                @Index(name = "idx_graph_edge_source", columnList = "tenant_id,source_id")
        })
@Getter
@Setter
@NoArgsConstructor
public class GraphEdgeEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "kb_id", nullable = false, length = 36)
    private String kbId;

    @Column(name = "source_id", nullable = false, length = 36)
    private String sourceId;

    @Column(name = "target_id", nullable = false, length = 36)
    private String targetId;

    @Column(nullable = false, length = 32)
    private String type;

    @Column(nullable = false)
    private double weight;

    /** 关系来源分块，用于图谱增强检索时回取原文。 */
    @Column(name = "source_chunk_id", length = 36)
    private String sourceChunkId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
