package com.oneai.graph.query;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.contract.graph.GraphDtos.GraphEdge;
import com.oneai.contract.graph.GraphDtos.GraphNode;
import com.oneai.contract.graph.GraphDtos.GraphSlice;
import com.oneai.dal.entity.OntologyEdgeEntity;
import com.oneai.dal.entity.OntologyInstanceEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyEdgeRepository;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 关系型图查询：把实例表当节点表、关系表当邻接表，逐跳 BFS 展开。
 *
 * <p>默认实现，不需要任何外部依赖，适合本地开发与中小规模数据。</p>
 */
@Component
@ConditionalOnProperty(name = "oneai.graph.engine", havingValue = "relational", matchIfMissing = true)
public class RelationalGraphEngine implements GraphQueryEngine {

    private static final int MAX_HOPS = 5;

    private final OntologyInstanceRepository instanceRepository;
    private final OntologyEdgeRepository edgeRepository;
    private final OntologyTypeRepository typeRepository;
    private final ObjectMapper objectMapper;

    public RelationalGraphEngine(OntologyInstanceRepository instanceRepository,
                                 OntologyEdgeRepository edgeRepository,
                                 OntologyTypeRepository typeRepository,
                                 ObjectMapper objectMapper) {
        this.instanceRepository = instanceRepository;
        this.edgeRepository = edgeRepository;
        this.typeRepository = typeRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public String engineName() {
        return "relational";
    }

    @Override
    public GraphSlice expand(String tenantId, String spaceId, Collection<String> seedIds, int maxHops, int nodeLimit) {
        if (seedIds == null || seedIds.isEmpty()) {
            return new GraphSlice(List.of(), List.of(), List.of(), false);
        }
        int hops = Math.max(1, Math.min(MAX_HOPS, maxHops));
        int limit = Math.max(1, nodeLimit);

        Map<String, OntologyTypeEntity> typeMap = typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId)
                .stream()
                .collect(Collectors.toMap(OntologyTypeEntity::getId, t -> t, (a, b) -> a));

        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        Map<String, GraphEdge> edges = new LinkedHashMap<>();

        List<OntologyInstanceEntity> seedEntities = instanceRepository.findAllById(seedIds).stream()
                .filter(e -> tenantId.equals(e.getTenantId()) && spaceId.equals(e.getSpaceId()))
                .toList();
        for (OntologyInstanceEntity seed : seedEntities) {
            nodes.put(seed.getId(), toNode(seed, typeMap, 0));
        }
        if (nodes.isEmpty()) {
            return new GraphSlice(List.of(), List.of(), List.of(), false);
        }

        Set<String> visited = new HashSet<>(nodes.keySet());
        List<String> frontier = new ArrayList<>(nodes.keySet());
        boolean truncated = false;

        for (int hop = 1; hop <= hops && !frontier.isEmpty(); hop++) {
            List<OntologyEdgeEntity> outgoing =
                    edgeRepository.findByFromIdIn(tenantId, spaceId, frontier);
            List<OntologyEdgeEntity> incoming =
                    edgeRepository.findByToIdIn(tenantId, spaceId, frontier);

            Set<String> candidates = new LinkedHashSet<>();
            List<HopEdge> hopEdges = new ArrayList<>();
            for (OntologyEdgeEntity edge : outgoing) {
                hopEdges.add(new HopEdge(edge, true));
                candidates.add(edge.getToId());
            }
            for (OntologyEdgeEntity edge : incoming) {
                hopEdges.add(new HopEdge(edge, false));
                candidates.add(edge.getFromId());
            }

            List<String> pending = candidates.stream().filter(id -> !visited.contains(id)).toList();
            if (nodes.size() + pending.size() > limit) {
                int room = Math.max(0, limit - nodes.size());
                pending = pending.subList(0, Math.min(room, pending.size()));
                truncated = true;
            }

            Map<String, OntologyInstanceEntity> loaded = instanceRepository.findAllById(pending).stream()
                    .collect(Collectors.toMap(OntologyInstanceEntity::getId, e -> e, (a, b) -> a));
            for (String id : pending) {
                OntologyInstanceEntity entity = loaded.get(id);
                if (entity != null) {
                    nodes.put(id, toNode(entity, typeMap, hop));
                }
            }

            for (HopEdge hopEdge : hopEdges) {
                OntologyEdgeEntity edge = hopEdge.edge();
                if (nodes.containsKey(edge.getFromId()) && nodes.containsKey(edge.getToId())) {
                    edges.putIfAbsent(edge.getId(), toEdge(edge, typeMap, hopEdge.forward()));
                }
            }

            visited.addAll(nodes.keySet());
            frontier = pending;
            if (truncated) {
                break;
            }
        }

        return new GraphSlice(
                new ArrayList<>(nodes.values()),
                new ArrayList<>(edges.values()),
                seedEntities.stream().map(OntologyInstanceEntity::getId).toList(),
                truncated);
    }

    private GraphNode toNode(OntologyInstanceEntity entity, Map<String, OntologyTypeEntity> typeMap, int hop) {
        OntologyTypeEntity type = typeMap.get(entity.getTypeId());
        return new GraphNode(
                entity.getId(),
                entity.getTypeId(),
                type == null ? "" : type.getApiName(),
                type == null ? "" : type.getDisplayName(),
                entity.getTitle(),
                entity.getBusinessKey(),
                hop,
                parseProperties(entity.getPropertiesJson()));
    }

    private GraphEdge toEdge(OntologyEdgeEntity edge, Map<String, OntologyTypeEntity> typeMap, boolean forward) {
        OntologyTypeEntity type = typeMap.get(edge.getRelationTypeId());
        return new GraphEdge(
                edge.getId(),
                edge.getRelationTypeId(),
                type == null ? "" : type.getDisplayName(),
                edge.getFromId(),
                edge.getToId(),
                forward);
    }

    private Map<String, Object> parseProperties(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }

    private record HopEdge(OntologyEdgeEntity edge, boolean forward) {
    }
}
