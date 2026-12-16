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
}
