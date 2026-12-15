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
 * 插件：把外部 HTTP 接口登记为可复用能力，供工作流与 Agent 调用。
 */
@Entity
@Table(name = "oneai_plugin",
        indexes = @Index(name = "idx_plugin_tenant", columnList = "tenant_id"))
@Getter
@Setter
@NoArgsConstructor
public class PluginEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(length = 512)
    private String description;

    /** HTTP / OPENAPI。 */
    @Column(nullable = false, length = 16)
    private String type;

    @Column(nullable = false, length = 16)
    private String method;

    @Column(nullable = false, length = 1024)
    private String url;

    /** 请求头 JSON，可包含 {{变量}} 占位符。 */
    @Lob
    @Column(columnDefinition = "TEXT")
    private String headers;

    /** OpenAPI 导入时保存原始 operation，便于前端展示参数说明。 */
    @Lob
    @Column(columnDefinition = "MEDIUMTEXT")
    private String schema;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
