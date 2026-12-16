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
 * 技能版本快照：发布时冻结提示词与参数，保证线上行为可复现。
 */
@Entity
@Table(name = "oneai_skill_version",
        indexes = {
                @Index(name = "idx_skill_version_skill", columnList = "tenant_id,skill_id"),
                @Index(name = "idx_skill_version_unique", columnList = "skill_id,version", unique = true)
        })
@Getter
@Setter
@NoArgsConstructor
public class SkillVersionEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "skill_id", nullable = false, length = 36)
    private String skillId;

    @Column(nullable = false)
    private int version;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String prompt;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String params;

    @Column(length = 512)
    private String changelog;

    @Column(name = "published_by", length = 36)
    private String publishedBy;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;
}
