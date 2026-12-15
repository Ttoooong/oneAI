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
 * 图谱实体节点：由知识库文本抽取，按租户 + 知识库隔离。
 */
@Entity
@Table(name = "oneai_graph_node",
        indexes = {
                @Index(name = "idx_graph_node_kb", columnList = "tenant_id,kb_id"),
                @Index(name = "idx_graph_node_name", columnList = "tenant_id,kb_id,name")
        })
@Getter
@Setter
@NoArgsConstructor
public class GraphNodeEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "kb_id", nullable = false, length = 36)
    private String kbId;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false, length = 32)
    private String type;

    /** 额外属性（JSON），例如来源分块数。 */
    @Lob
    @Column(columnDefinition = "TEXT")
    private String properties;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
