package com.oneai.graph;

import java.util.Collection;
import java.util.List;

/**
 * 图谱存储端口：默认持久化到关系库，可切换 Neo4j 或内存实现。
 *
 * <p>所有方法都显式带租户与知识库，越权查询在存储层就不可能发生。
 */
public interface GraphStore {

    GraphNode upsertNode(String tenantId, String kbId, String name, String type);

    GraphEdge upsertEdge(String tenantId, String kbId, String sourceId, String targetId,
                         String type, double weight, String sourceChunkId);

    List<GraphNode> findNodesByName(String tenantId, String kbId, Collection<String> names);

    List<GraphNode> nodesByIds(String tenantId, Collection<String> ids);

    List<GraphNode> listNodes(String tenantId, String kbId);

    List<GraphEdge> listEdges(String tenantId, String kbId);

    List<GraphEdge> edgesFrom(String tenantId, String kbId, Collection<String> nodeIds);

    long countNodes(String tenantId, String kbId);

    long countEdges(String tenantId, String kbId);

    void deleteByKb(String tenantId, String kbId);
}
