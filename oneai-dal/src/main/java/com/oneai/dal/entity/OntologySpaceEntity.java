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
 * 本体空间：一个业务域的本体容器，对应「机械传动域 / mech_drive」这类域。
 * 类型、实例、映射、定义包都归属于某个空间。
 */
@Entity
@Table(name = "oneai_ontology_space",
        indexes = @Index(name = "idx_ontology_space_tenant", columnList = "tenant_id,space_key"))
@Getter
@Setter
@NoArgsConstructor
public class OntologySpaceEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    /** 空间标识，租户内唯一，例如 mech_drive。 */
    @Column(name = "space_key", nullable = false, length = 64)
    private String spaceKey;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(length = 512)
    private String description;

    /** 图标字符，用于前端空间切换器。 */
    @Column(length = 8)
    private String icon;

    /** ACTIVE / ARCHIVED。 */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
