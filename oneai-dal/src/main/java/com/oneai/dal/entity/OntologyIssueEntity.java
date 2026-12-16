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
 * 本体问题：既装「本体缺口」也装「健康问题」，用 {@code kind} 区分。
 *
 * <ul>
 *   <li>GAP：覆盖度类缺口，例如类型有定义但没有任何实例、关系两端类型不匹配。</li>
 *   <li>HEALTH：结构性问题，例如属性缺少描述、孤立实例、悬空边。</li>
 * </ul>
 */
@Entity
@Table(name = "oneai_ontology_issue",
        indexes = @Index(name = "idx_ontology_issue_space", columnList = "tenant_id,space_id,kind,status"))
@Getter
@Setter
@NoArgsConstructor
public class OntologyIssueEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "space_id", nullable = false, length = 36)
    private String spaceId;

    /** GAP / HEALTH。 */
    @Column(nullable = false, length = 16)
    private String kind;

    /** INFO / WARN / ERROR。 */
    @Column(nullable = false, length = 16)
    private String severity;

    /** 问题编码，便于前端做聚合与跳转，例如 EMPTY_TYPE / DANGLING_EDGE。 */
    @Column(nullable = false, length = 64)
    private String code;

    @Column(nullable = false, length = 512)
    private String message;

    /** TYPE / GROUP / INSTANCE / EDGE。 */
    @Column(name = "target_kind", length = 16)
    private String targetKind;

    @Column(name = "target_id", length = 36)
    private String targetId;

    /** OPEN / RESOLVED / IGNORED。 */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
