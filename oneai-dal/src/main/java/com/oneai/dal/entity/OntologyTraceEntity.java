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
 * 推理路径轨迹：每次 GraphRAG 构建上下文都留一条，用于回答"这条结论是怎么推出来的"。
 *
 * <p>存的是检索时的种子、子图与事实行快照，而不是引用实例 ID：
 * 图谱会被修改，追溯要能还原"当时的依据"。</p>
 */
@Entity
@Table(name = "oneai_ontology_trace",
        indexes = @Index(name = "idx_ontology_trace_space", columnList = "tenant_id,space_id,created_at"))
@Getter
@Setter
@NoArgsConstructor
public class OntologyTraceEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "space_id", nullable = false, length = 36)
    private String spaceId;

    @Column(nullable = false, length = 1024)
    private String query;

    /** 触发来源：CHAT / WORKFLOW / MANUAL / TEXT2CYPHER。 */
    @Column(nullable = false, length = 16)
    private String origin;

    @Column(name = "seed_titles_json", columnDefinition = "TEXT")
    private String seedTitlesJson;

    /** GraphSlice 序列化快照，含节点与边的当时状态。 */
    @Lob
    @Column(name = "slice_json", columnDefinition = "TEXT")
    private String sliceJson;

    @Lob
    @Column(name = "facts_json", columnDefinition = "TEXT")
    private String factsJson;

    @Lob
    @Column(name = "text", columnDefinition = "TEXT")
    private String text;

    @Column(name = "node_count", nullable = false)
    private int nodeCount;

    @Column(name = "edge_count", nullable = false)
    private int edgeCount;

    @Column(name = "fact_count", nullable = false)
    private int factCount;

    @Column(name = "elapsed_ms", nullable = false)
    private long elapsedMs;

    /** 关联的助手消息与会话，便于从回答跳到依据。 */
    @Column(name = "message_id", length = 36)
    private String messageId;

    @Column(name = "session_id", length = 36)
    private String sessionId;

    /** 用户反馈：true 有用 / false 无用 / null 未评价。 */
    @Column(name = "useful")
    private Boolean useful;

    @Column(length = 512)
    private String feedback;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
