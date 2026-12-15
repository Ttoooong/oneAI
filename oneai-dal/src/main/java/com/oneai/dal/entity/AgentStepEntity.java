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
 * Agent 单步轨迹。{@code type} 取值 THOUGHT / TOOL_CALL / ANSWER。
 */
@Entity
@Table(name = "oneai_agent_step",
        indexes = @Index(name = "idx_agent_step_run_seq", columnList = "tenant_id,run_id,seq"))
@Getter
@Setter
@NoArgsConstructor
public class AgentStepEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "run_id", nullable = false, length = 36)
    private String runId;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(nullable = false)
    private int seq;

    @Column(nullable = false, length = 16)
    private String type;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String thought;

    @Column(name = "tool_name", length = 96)
    private String toolName;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String arguments;

    @Lob
    @Column(name = "result_text", columnDefinition = "TEXT")
    private String result;

    @Column(name = "latency_ms", nullable = false)
    private long latencyMs;

    @Column(name = "ok", nullable = false)
    private boolean ok;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
