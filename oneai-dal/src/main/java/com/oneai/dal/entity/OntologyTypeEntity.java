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
 * 本体类型定义，用 {@code kind} 区分四类：
 * OBJECT 对象类型 / RELATION 关系类型 / ACTION 动作类型 / FUNCTION 函数。
 *
 * <p>四类共享同一张表的原因：它们都要挂类型组、都要参与搜索、都要进历史与定义包，
 * 差异部分放在 {@code definitionJson} 里由各自的 schema 描述。</p>
 */
@Entity
@Table(name = "oneai_ontology_type",
        indexes = {
                @Index(name = "idx_ontology_type_space", columnList = "tenant_id,space_id,kind"),
                @Index(name = "idx_ontology_type_api", columnList = "tenant_id,space_id,api_name")
        })
@Getter
@Setter
@NoArgsConstructor
public class OntologyTypeEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "space_id", nullable = false, length = 36)
    private String spaceId;

    /** OBJECT / RELATION / ACTION / FUNCTION。 */
    @Column(nullable = false, length = 16)
    private String kind;

    /** 程序内唯一名，小驼峰，例如 Coupling。 */
    @Column(name = "api_name", nullable = false, length = 128)
    private String apiName;

    @Column(name = "display_name", nullable = false, length = 128)
    private String displayName;

    @Column(length = 1024)
    private String description;

    @Column(name = "group_id", length = 36)
    private String groupId;

    /**
     * 类型详细定义（JSON）：
     * 对象类型存属性列表，关系类型存 source/target 与基数，动作类型存参数与校验，函数存表达式。
     */
    @Lob
    @Column(name = "definition_json", columnDefinition = "TEXT")
    private String definitionJson;

    /** ACTIVE / HIDDEN。隐藏的类型不出现在目录与检索里，但按名字仍可访问。 */
    @Column(nullable = false, length = 16)
    private String status;

    /** 统计用：该类型下的实例数量，写入时同步维护。 */
    @Column(name = "instance_count", nullable = false)
    private int instanceCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
