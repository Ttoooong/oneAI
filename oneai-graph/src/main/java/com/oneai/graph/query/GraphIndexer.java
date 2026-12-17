package com.oneai.graph.query;

import com.oneai.dal.entity.OntologyEdgeEntity;
import com.oneai.dal.entity.OntologyInstanceEntity;

/**
 * 图索引写入器：把实例与关系同步到外部图库。
 *
 * <p>关系型引擎下实例本身就存在关系库里，无需额外同步，使用空实现；
 * Neo4j 引擎下负责把数据镜像进图库，查询时才能走 Cypher。</p>
 */
public interface GraphIndexer {

    void upsertInstance(OntologyInstanceEntity entity);

    void upsertEdge(OntologyEdgeEntity edge);

    void deleteInstance(String tenantId, String spaceId, String instanceId);

    void deleteEdgesOfType(String tenantId, String spaceId, String relationTypeId);

    void deleteEdgesOfInstance(String tenantId, String spaceId, String instanceId);

    /** 删除整个空间的镜像数据，用于空间删除或重建索引。 */
    default void deleteSpace(String tenantId, String spaceId) {
        // 关系型引擎无需清理
    }

    /** 图库中的节点数量，用于一致性校验；不支持时返回 -1。 */
    default long countNodes(String tenantId, String spaceId) {
        return -1;
    }

    /** 图库中的关系数量，用于一致性校验；不支持时返回 -1。 */
    default long countEdges(String tenantId, String spaceId) {
        return -1;
    }
}
