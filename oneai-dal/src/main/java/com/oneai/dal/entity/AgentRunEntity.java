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
 * Agent 运行记录。一次运行对应一次 ReAct 会话，步骤单独存表，便于回放与计费审计。
 */
@Entity
@Table(name = "oneai_agent_run",
        indexes = {
                @Index(name = "idx_agent_run_app_time", columnList = "tenant_id,app_id,created_at"),
                @Index(name = "idx_agent_run_tenant_time", columnList = "tenant_id,created_at")
        })
@Getter
@Setter
@NoArgsConstructor
public class AgentRunEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "app_id", nullable = false, length = 36)
    private String appId;

    @Column(name = "user_id", length = 36)
    private String userId;

    /** SUCCESS / FAILED */
    @Column(nullable = false, length = 16)
    private String status;

    @Lob
    @Column(name = "input_text", columnDefinition = "TEXT")
    private String input;

    @Lob
    @Column(name = "output_text", columnDefinition = "TEXT")
    private String output;

    @Column(name = "prompt_tokens", nullable = false)
    private int promptTokens;

    @Column(name = "completion_tokens", nullable = false)
    private int completionTokens;

    @Column(name = "step_count", nullable = false)
    private int stepCount;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String error;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
