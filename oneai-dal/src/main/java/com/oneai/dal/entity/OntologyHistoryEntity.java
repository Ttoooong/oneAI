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
 * 本体变更历史：类型、组、映射的每次写入都留一条快照，支持回溯与回滚。
 */
@Entity
@Table(name = "oneai_ontology_history",
        indexes = @Index(name = "idx_ontology_history_space", columnList = "tenant_id,space_id,created_at"))
@Getter
@Setter
@NoArgsConstructor
public class OntologyHistoryEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "space_id", nullable = false, length = 36)
    private String spaceId;

    /** TYPE / GROUP / MAPPING / INSTANCE / PACKAGE。 */
    @Column(name = "target_kind", nullable = false, length = 16)
    private String targetKind;

    @Column(name = "target_id", length = 36)
    private String targetId;

    @Column(name = "target_name", length = 256)
    private String targetName;

    /** CREATE / UPDATE / DELETE / PUBLISH / RESTORE。 */
    @Column(nullable = false, length = 16)
    private String action;

    @Lob
    @Column(name = "before_json", columnDefinition = "TEXT")
    private String beforeJson;

    @Lob
    @Column(name = "after_json", columnDefinition = "TEXT")
    private String afterJson;

    @Column(name = "operator_id", length = 36)
    private String operatorId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
