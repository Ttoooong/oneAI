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
 * 对象实例：某个对象类型下的具体实体，例如「梅花联轴器 ML-8」。
 * 属性值以 JSON 存放，键为对象类型里定义的属性 apiName。
 */
@Entity
@Table(name = "oneai_ontology_instance",
        indexes = {
                @Index(name = "idx_ontology_instance_type", columnList = "tenant_id,space_id,type_id"),
                @Index(name = "idx_ontology_instance_key", columnList = "tenant_id,space_id,business_key")
        })
@Getter
@Setter
@NoArgsConstructor
public class OntologyInstanceEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "space_id", nullable = false, length = 36)
    private String spaceId;

    @Column(name = "type_id", nullable = false, length = 36)
    private String typeId;

    /** 业务主键，类型内唯一，用于幂等导入与按名检索。 */
    @Column(name = "business_key", nullable = false, length = 256)
    private String businessKey;

    /** 展示标题，检索命中时直接展示。 */
    @Column(nullable = false, length = 512)
    private String title;

    @Lob
    @Column(name = "properties_json", columnDefinition = "TEXT")
    private String propertiesJson;

    /** 检索用全文：标题 + 关键属性拼接，写入时生成。用 varchar 而非 CLOB，否则 upper() 无法作用于该列。 */
    @Column(name = "search_text", length = 4000)
    private String searchText;

    /** 数据来源：MANUAL 手工录入 / EXTRACT 模型抽取 / MAPPING 映射导入 / API 接口写入。 */
    @Column(nullable = false, length = 16)
    private String source;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
