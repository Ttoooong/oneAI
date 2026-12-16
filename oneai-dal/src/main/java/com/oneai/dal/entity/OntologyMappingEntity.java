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
 * 声明式映射：把外部数据源（知识库文档、接口、表格）按规则映射成对象实例与关系。
 * 这是「知识库 → 本体」灌数据的配置载体。
 */
@Entity
@Table(name = "oneai_ontology_mapping",
        indexes = @Index(name = "idx_ontology_mapping_space", columnList = "tenant_id,space_id"))
@Getter
@Setter
@NoArgsConstructor
public class OntologyMappingEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "space_id", nullable = false, length = 36)
    private String spaceId;

    @Column(nullable = false, length = 128)
    private String name;

    /** KB_DOCUMENT 知识库文档 / TEXT 手工文本 / API 接口。 */
    @Column(name = "source_kind", nullable = false, length = 24)
    private String sourceKind;

    /** 数据源引用：知识库时存 kbId。 */
    @Column(name = "source_ref", length = 36)
    private String sourceRef;

    /** 目标对象类型；为空表示由抽取自行判定类型。 */
    @Column(name = "target_type_id", length = 36)
    private String targetTypeId;

    /** 抽取提示词与字段映射规则（JSON）。 */
    @Lob
    @Column(name = "rules_json", columnDefinition = "TEXT")
    private String rulesJson;

    /** IDLE / RUNNING / DONE / FAILED。 */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "last_run_at")
    private Instant lastRunAt;

    @Column(name = "last_run_summary", length = 1024)
    private String lastRunSummary;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
