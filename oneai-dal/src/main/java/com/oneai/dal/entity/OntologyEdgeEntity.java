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
 * 关系实例（边）：两个对象实例之间的一条有向关系。
 */
@Entity
@Table(name = "oneai_ontology_edge",
        indexes = {
                @Index(name = "idx_ontology_edge_from", columnList = "tenant_id,space_id,from_id"),
                @Index(name = "idx_ontology_edge_to", columnList = "tenant_id,space_id,to_id"),
                @Index(name = "idx_ontology_edge_rel", columnList = "tenant_id,space_id,relation_type_id")
        })
@Getter
@Setter
@NoArgsConstructor
public class OntologyEdgeEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "space_id", nullable = false, length = 36)
    private String spaceId;

    @Column(name = "relation_type_id", nullable = false, length = 36)
    private String relationTypeId;

    @Column(name = "from_id", nullable = false, length = 36)
    private String fromId;

    @Column(name = "to_id", nullable = false, length = 36)
    private String toId;

    @Lob
    @Column(name = "properties_json", columnDefinition = "TEXT")
    private String propertiesJson;

    @Column(nullable = false, length = 16)
    private String source;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
