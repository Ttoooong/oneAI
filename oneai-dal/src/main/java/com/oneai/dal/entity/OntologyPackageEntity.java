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
 * 定义包：一次可评审、可发布的类型快照。
 * 内容是把空间内的类型与组序列化后的 JSON，便于版本对比与回滚。
 */
@Entity
@Table(name = "oneai_ontology_package",
        indexes = @Index(name = "idx_ontology_package_space", columnList = "tenant_id,space_id"))
@Getter
@Setter
@NoArgsConstructor
public class OntologyPackageEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "space_id", nullable = false, length = 36)
    private String spaceId;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false, length = 32)
    private String version;

    @Lob
    @Column(name = "content_json", columnDefinition = "TEXT")
    private String contentJson;

    /** DRAFT / REVIEW / PUBLISHED / REJECTED。 */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "type_count", nullable = false)
    private int typeCount;

    @Column(name = "group_count", nullable = false)
    private int groupCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;
}
