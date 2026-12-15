package com.oneai.graph;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.dal.entity.GraphEdgeEntity;
import com.oneai.dal.entity.GraphNodeEntity;
import com.oneai.dal.repo.GraphEdgeRepository;
import com.oneai.dal.repo.GraphNodeRepository;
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
 * 关系库实现：节点与关系直接落 MySQL/H2，零额外依赖，适合单体内默认部署。
 */
@Component
@ConditionalOnProperty(name = "oneai.graph.store", havingValue = "jdbc", matchIfMissing = true)
public class JdbcGraphStore implements GraphStore {

    private final GraphNodeRepository nodeRepository;
    private final GraphEdgeRepository edgeRepository;
    private final ObjectMapper objectMapper;

    public JdbcGraphStore(GraphNodeRepository nodeRepository, GraphEdgeRepository edgeRepository,
                          ObjectMapper objectMapper) {
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public GraphNode upsertNode(String tenantId, String kbId, String name, String type) {
        GraphNodeEntity entity = nodeRepository.findFirstByTenantIdAndKbIdAndName(tenantId, kbId, name)
                .orElseGet(() -> {
                    GraphNodeEntity created = new GraphNodeEntity();
                    created.setId(UUID.randomUUID().toString());
                    created.setTenantId(tenantId);
                    created.setKbId(kbId);
                    created.setName(name);
                    created.setType(type);
                    created.setProperties("{}");
                    created.setCreatedAt(Instant.now());
                    return created;
                });
        return toDomain(nodeRepository.save(entity));
    }

    @Override
    public GraphEdge upsertEdge(String tenantId, String kbId, String sourceId, String targetId,
                                String type, double weight, String sourceChunkId) {
        GraphEdgeEntity entity = edgeRepository
                .findFirstByTenantIdAndKbIdAndSourceIdAndTargetIdAndType(tenantId, kbId, sourceId,
                        targetId, type)
                .orElseGet(() -> {
                    GraphEdgeEntity created = new GraphEdgeEntity();
                    created.setId(UUID.randomUUID().toString());
                    created.setTenantId(tenantId);
                    created.setKbId(kbId);
                    created.setSourceId(sourceId);
                    created.setTargetId(targetId);
                    created.setType(type);
                    created.setCreatedAt(Instant.now());
                    return created;
                });
        entity.setWeight(Math.max(entity.getWeight(), weight));
        if (sourceChunkId != null) {
            entity.setSourceChunkId(sourceChunkId);
        }
        return toDomain(edgeRepository.save(entity));
    }

    @Override
    public List<GraphNode> findNodesByName(String tenantId, String kbId, Collection<String> names) {
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        return nodeRepository.findByTenantIdAndKbIdAndNameIn(tenantId, kbId, names).stream()
                .map(this::toDomain).toList();
    }

    @Override
    public List<GraphNode> nodesByIds(String tenantId, Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return nodeRepository.findByTenantIdAndIdIn(tenantId, ids).stream().map(this::toDomain).toList();
    }

    @Override
    public List<GraphNode> listNodes(String tenantId, String kbId) {
        return nodeRepository.findByTenantIdAndKbIdOrderByCreatedAtAsc(tenantId, kbId).stream()
                .map(this::toDomain).toList();
    }

    @Override
    public List<GraphEdge> listEdges(String tenantId, String kbId) {
        return edgeRepository.findByTenantIdAndKbIdOrderByCreatedAtAsc(tenantId, kbId).stream()
                .map(this::toDomain).toList();
    }

    @Override
    public List<GraphEdge> edgesFrom(String tenantId, String kbId, Collection<String> nodeIds) {
        if (nodeIds == null || nodeIds.isEmpty()) {
            return List.of();
        }
        List<GraphEdge> edges = new ArrayList<>();
        edgeRepository.findByTenantIdAndKbIdAndSourceIdIn(tenantId, kbId, nodeIds)
                .forEach(edge -> edges.add(toDomain(edge)));
        edgeRepository.findByTenantIdAndKbIdAndTargetIdIn(tenantId, kbId, nodeIds)
                .forEach(edge -> edges.add(toDomain(edge)));
        return edges;
    }

    @Override
    public long countNodes(String tenantId, String kbId) {
        return nodeRepository.countByTenantIdAndKbId(tenantId, kbId);
    }

    @Override
    public long countEdges(String tenantId, String kbId) {
        return edgeRepository.countByTenantIdAndKbId(tenantId, kbId);
    }

    @Override
    public void deleteByKb(String tenantId, String kbId) {
        edgeRepository.deleteByTenantIdAndKbId(tenantId, kbId);
        nodeRepository.deleteByTenantIdAndKbId(tenantId, kbId);
    }

    private GraphNode toDomain(GraphNodeEntity entity) {
        return new GraphNode(entity.getId(), entity.getTenantId(), entity.getKbId(), entity.getName(),
                entity.getType(), readProperties(entity.getProperties()));
    }

    private GraphEdge toDomain(GraphEdgeEntity entity) {
        return new GraphEdge(entity.getId(), entity.getTenantId(), entity.getKbId(),
                entity.getSourceId(), entity.getTargetId(), entity.getType(), entity.getWeight(),
                entity.getSourceChunkId());
    }

    private Map<String, Object> readProperties(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (Exception ex) {
            return Map.of();
        }
    }
}
