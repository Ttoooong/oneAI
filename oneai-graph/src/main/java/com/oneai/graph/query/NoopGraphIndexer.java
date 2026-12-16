package com.oneai.graph.query;

import com.oneai.dal.entity.OntologyEdgeEntity;
import com.oneai.dal.entity.OntologyInstanceEntity;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 空索引器：关系型引擎下无需同步外部图库。
 */
@Component
@ConditionalOnProperty(name = "oneai.graph.engine", havingValue = "relational", matchIfMissing = true)
public class NoopGraphIndexer implements GraphIndexer {

    @Override
    public void upsertInstance(OntologyInstanceEntity entity) {
        // 关系型引擎直接读实例表，不需要镜像
    }

    @Override
    public void upsertEdge(OntologyEdgeEntity edge) {
        // 同上
    }

    @Override
    public void deleteInstance(String tenantId, String spaceId, String instanceId) {
        // 同上
    }

    @Override
    public void deleteEdgesOfType(String tenantId, String spaceId, String relationTypeId) {
        // 同上
    }

    @Override
    public void deleteEdgesOfInstance(String tenantId, String spaceId, String instanceId) {
        // 同上
    }
}
