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
 * HTTP 插件：把外部接口包装成工作流节点与 Agent 工具。
 * 请求参数以模板变量渲染，便于在不同应用间复用同一插件。
 */
@Entity
@Table(name = "oneai_plugin",
        indexes = @Index(name = "idx_plugin_tenant", columnList = "tenant_id,created_at"))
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

    @Column(nullable = false, length = 8)
    private String method;

    @Column(nullable = false, length = 1024)
    private String url;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String headers;

    @Lob
    @Column(name = "body_template", columnDefinition = "TEXT")
    private String bodyTemplate;

    /** 参数声明，JSON 数组，元素为 {name,type,description,required}。 */
    @Lob
    @Column(columnDefinition = "TEXT")
    private String params;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
