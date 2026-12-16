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
 * 技能：可复用的能力单元，由一段系统提示词 + 参数说明组成，可被 Agent 与工作流引用。
 */
@Entity
@Table(name = "oneai_skill",
        indexes = @Index(name = "idx_skill_tenant", columnList = "tenant_id"))
@Getter
@Setter
@NoArgsConstructor
public class SkillEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(length = 512)
    private String description;

    @Column(nullable = false, length = 32)
    private String category;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String prompt;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String params;

    @Column(nullable = false)
    private boolean enabled;

    @Column(nullable = false)
    private boolean builtin;

    @Column(name = "usage_count", nullable = false)
    private int usageCount;

    /** 已发布的版本号，0 表示从未发布（执行时回退到当前草稿）。 */
    @Column(name = "published_version", nullable = false)
    private int publishedVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
