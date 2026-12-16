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
 * 类型组：对象类型、关系类型的逻辑分组，用于目录树归类。
 */
@Entity
@Table(name = "oneai_ontology_group",
        indexes = @Index(name = "idx_ontology_group_space", columnList = "tenant_id,space_id"))
@Getter
@Setter
@NoArgsConstructor
public class OntologyGroupEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "space_id", nullable = false, length = 36)
    private String spaceId;

    @Column(name = "group_key", nullable = false, length = 128)
    private String groupKey;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(length = 512)
    private String description;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
