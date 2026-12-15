package com.oneai.graph;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 内存实现：不依赖数据库，供单测与无状态演示使用（重启即清空）。
 */
@Component
@ConditionalOnProperty(name = "oneai.graph.store", havingValue = "memory")
public class InMemoryGraphStore implements GraphStore {

    private final Map<String, GraphNode> nodes = new LinkedHashMap<>();
    private final Map<String, GraphEdge> edges = new LinkedHashMap<>();

    @Override
    public synchronized GraphNode upsertNode(String tenantId, String kbId, String name, String type) {
        for (GraphNode node : nodes.values()) {
            if (node.tenantId().equals(tenantId) && node.kbId().equals(kbId)
                    && node.name().equals(name)) {
                return node;
            }
        }
        GraphNode node = new GraphNode(UUID.randomUUID().toString(), tenantId, kbId, name, type,
                Map.of("createdAt", Instant.now().toString()));
        nodes.put(node.id(), node);
        return node;
    }

    @Override
    public synchronized GraphEdge upsertEdge(String tenantId, String kbId, String sourceId,
                                             String targetId, String type, double weight,
                                             String sourceChunkId) {
        for (GraphEdge edge : edges.values()) {
            if (edge.tenantId().equals(tenantId) && edge.kbId().equals(kbId)
                    && edge.sourceId().equals(sourceId) && edge.targetId().equals(targetId)
                    && edge.type().equals(type)) {
                return edge;
            }
        }
        GraphEdge edge = new GraphEdge(UUID.randomUUID().toString(), tenantId, kbId, sourceId,
                targetId, type, weight, sourceChunkId);
        edges.put(edge.id(), edge);
        return edge;
    }

    @Override
    public synchronized List<GraphNode> findNodesByName(String tenantId, String kbId,
                                                        Collection<String> names) {
        List<GraphNode> matched = new ArrayList<>();
        for (GraphNode node : nodes.values()) {
            if (node.tenantId().equals(tenantId) && node.kbId().equals(kbId)
                    && names.contains(node.name())) {
                matched.add(node);
            }
        }
        return matched;
    }

    @Override
    public synchronized List<GraphNode> nodesByIds(String tenantId, Collection<String> ids) {
        List<GraphNode> matched = new ArrayList<>();
        for (String id : ids) {
            GraphNode node = nodes.get(id);
            if (node != null && node.tenantId().equals(tenantId)) {
                matched.add(node);
            }
        }
        return matched;
    }

    @Override
    public synchronized List<GraphNode> listNodes(String tenantId, String kbId) {
        return nodes.values().stream()
                .filter(node -> node.tenantId().equals(tenantId) && node.kbId().equals(kbId))
                .toList();
    }

    @Override
    public synchronized List<GraphEdge> listEdges(String tenantId, String kbId) {
        return edges.values().stream()
                .filter(edge -> edge.tenantId().equals(tenantId) && edge.kbId().equals(kbId))
                .toList();
    }

    @Override
    public synchronized List<GraphEdge> edgesFrom(String tenantId, String kbId,
                                                  Collection<String> nodeIds) {
        return edges.values().stream()
                .filter(edge -> edge.tenantId().equals(tenantId) && edge.kbId().equals(kbId)
                        && (nodeIds.contains(edge.sourceId()) || nodeIds.contains(edge.targetId())))
                .toList();
    }

    @Override
    public synchronized long countNodes(String tenantId, String kbId) {
        return listNodes(tenantId, kbId).size();
    }

    @Override
    public synchronized long countEdges(String tenantId, String kbId) {
        return listEdges(tenantId, kbId).size();
    }

    @Override
    public synchronized void deleteByKb(String tenantId, String kbId) {
        edges.values().removeIf(edge -> edge.tenantId().equals(tenantId) && edge.kbId().equals(kbId));
        nodes.values().removeIf(node -> node.tenantId().equals(tenantId) && node.kbId().equals(kbId));
    }
}
