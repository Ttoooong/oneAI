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
 * MCP 服务器注册信息。
 *
 * <p>{@code tools} 缓存最近一次 {@code tools/list} 的结果；{@code status} 为 UNKNOWN / CONNECTED / ERROR。
 */
@Entity
@Table(name = "oneai_mcp_server",
        indexes = @Index(name = "idx_mcp_server_tenant", columnList = "tenant_id"))
@Getter
@Setter
@NoArgsConstructor
public class McpServerEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false, length = 512)
    private String endpoint;

    @Column(nullable = false, length = 16)
    private String transport;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String headers;

    @Column(nullable = false)
    private boolean enabled;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "last_error", length = 1024)
    private String lastError;

    /** 最近一次健康检查时间。 */
    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    /** 连续失败次数，健康检查成功后归零。 */
    @Column(name = "consecutive_failures", nullable = false)
    private int consecutiveFailures;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String tools;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
