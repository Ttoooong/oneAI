package com.oneai.graph;

import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.GraphEdgeView;
import com.oneai.contract.graph.GraphDtos.GraphIngestView;
import com.oneai.contract.graph.GraphDtos.GraphNodeView;
import com.oneai.contract.graph.GraphDtos.GraphSearchView;
import com.oneai.contract.graph.GraphDtos.GraphSnippet;
import com.oneai.contract.graph.GraphDtos.GraphStatsView;
import com.oneai.contract.graph.GraphDtos.GraphView;
import com.oneai.dal.entity.KbChunkEntity;
import com.oneai.dal.repo.KbChunkRepository;
import com.oneai.dal.repo.KnowledgeBaseRepository;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 图谱服务：抽取入库、图谱查询与图谱增强检索。
 *
 * <p>增强检索思路：先按查询抽取实体并命中节点，再做有限跳数扩展，
 * 用关系来源分块回取原文片段，与向量检索形成互补（精确关系 + 语义召回）。
 */
@Service
public class GraphService {

    private static final int MAX_VIEW_NODES = 300;
    private static final int MAX_VIEW_EDGES = 500;
    private static final int MAX_SNIPPETS = 5;
    private static final int SNIPPET_LENGTH = 400;

    private final GraphStore store;
    private final GraphExtractor extractor;
    private final KnowledgeBaseRepository kbRepository;
    private final KbChunkRepository chunkRepository;

    public GraphService(GraphStore store, GraphExtractor extractor,
                        KnowledgeBaseRepository kbRepository, KbChunkRepository chunkRepository) {
        this.store = store;
        this.extractor = extractor;
        this.kbRepository = kbRepository;
        this.chunkRepository = chunkRepository;
    }

    @Transactional
    public GraphIngestView ingestText(String tenantId, String kbId, String sourceChunkId, String text) {
        requireKb(tenantId, kbId);
        int[] counts = extractInto(tenantId, kbId, sourceChunkId, text);
        return new GraphIngestView(counts[0], counts[1], store.countNodes(tenantId, kbId),
                store.countEdges(tenantId, kbId));
    }

    @Transactional
    public GraphIngestView ingestDocument(String tenantId, String kbId, String documentId) {
        requireKb(tenantId, kbId);
        List<KbChunkEntity> chunks =
                chunkRepository.findByTenantIdAndDocumentIdOrderBySeqAsc(tenantId, documentId).stream()
                        .filter(chunk -> kbId.equals(chunk.getKbId()) && chunk.isEnabled())
                        .toList();
        if (chunks.isEmpty()) {
            throw ApiException.notFound("文档没有可抽取的分块");
        }
        int entities = 0;
        int relations = 0;
        for (KbChunkEntity chunk : chunks) {
            String text = chunk.getQuestion() == null || chunk.getQuestion().isBlank()
                    ? chunk.getContent() : chunk.getQuestion() + "\n" + chunk.getContent();
            int[] counts = extractInto(tenantId, kbId, chunk.getId(), text);
            entities += counts[0];
            relations += counts[1];
        }
        return new GraphIngestView(entities, relations, store.countNodes(tenantId, kbId),
                store.countEdges(tenantId, kbId));
    }

    @Transactional(readOnly = true)
    public GraphView graph(String tenantId, String kbId) {
        requireKb(tenantId, kbId);
        List<GraphNode> nodes = store.listNodes(tenantId, kbId).stream()
                .limit(MAX_VIEW_NODES).toList();
        Map<String, String> names = new LinkedHashMap<>();
        nodes.forEach(node -> names.put(node.id(), node.name()));
        List<GraphEdgeView> edges = store.listEdges(tenantId, kbId).stream()
                .limit(MAX_VIEW_EDGES)
                .map(edge -> toEdgeView(edge, names))
                .toList();
        return new GraphView(nodes.stream().map(GraphService::toNodeView).toList(), edges);
    }

    @Transactional(readOnly = true)
    public GraphStatsView stats(String tenantId, String kbId) {
        requireKb(tenantId, kbId);
        return new GraphStatsView(store.countNodes(tenantId, kbId), store.countEdges(tenantId, kbId));
    }

    @Transactional(readOnly = true)
    public GraphSearchView search(String tenantId, String kbId, String query, Integer depth) {
        requireKb(tenantId, kbId);
        int maxDepth = depth == null ? 1 : Math.min(Math.max(depth, 1), 3);
        String queryText = query == null ? "" : query.strip();

        Set<String> names = new LinkedHashSet<>();
        extractor.extract(queryText).entities().forEach(entity -> names.add(entity.name()));
        if (queryText.length() >= 2 && queryText.length() <= 24) {
            names.add(queryText);
        }
        List<GraphNode> matched = store.findNodesByName(tenantId, kbId, names);
        if (matched.isEmpty() && !queryText.isBlank()) {
            String lower = queryText.toLowerCase();
            matched = store.listNodes(tenantId, kbId).stream()
                    .filter(node -> node.name().toLowerCase().contains(lower)
                            || lower.contains(node.name().toLowerCase()))
                    .limit(20).toList();
        }

        Map<String, GraphNode> visited = new LinkedHashMap<>();
        matched.forEach(node -> visited.put(node.id(), node));
        Map<String, GraphEdge> edges = new LinkedHashMap<>();
        Set<String> frontier = new LinkedHashSet<>(visited.keySet());
        for (int step = 0; step < maxDepth && !frontier.isEmpty(); step++) {
            List<GraphEdge> expanded = store.edgesFrom(tenantId, kbId, frontier).stream()
                    .filter(edge -> !edges.containsKey(edge.id()))
                    .toList();
            if (expanded.isEmpty()) {
                break;
            }
            expanded.forEach(edge -> edges.put(edge.id(), edge));
            Set<String> nextIds = expanded.stream()
                    .flatMap(edge -> Stream.of(edge.sourceId(), edge.targetId()))
                    .filter(id -> !visited.containsKey(id))
                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
            if (nextIds.isEmpty()) {
                break;
            }
            store.nodesByIds(tenantId, nextIds).forEach(node -> visited.put(node.id(), node));
            frontier = nextIds;
        }

        Map<String, String> nodeNames = new LinkedHashMap<>();
        visited.values().forEach(node -> nodeNames.put(node.id(), node.name()));
        List<GraphEdgeView> edgeViews = edges.values().stream()
                .map(edge -> toEdgeView(edge, nodeNames)).toList();
        return new GraphSearchView(queryText,
                visited.values().stream().map(GraphService::toNodeView).toList(),
                edgeViews, snippets(tenantId, edges.values(), nodeNames));
    }

    @Transactional
    public void deleteGraph(String tenantId, String kbId) {
        requireKb(tenantId, kbId);
        store.deleteByKb(tenantId, kbId);
    }

    private int[] extractInto(String tenantId, String kbId, String sourceChunkId, String text) {
        GraphExtractor.Extraction extraction = extractor.extract(text);
        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        for (GraphExtractor.Entity entity : extraction.entities()) {
            nodes.computeIfAbsent(entity.name(),
                    name -> store.upsertNode(tenantId, kbId, name, entity.type()));
        }
        int relations = 0;
        for (GraphExtractor.Relation relation : extraction.relations()) {
            GraphNode source = nodes.computeIfAbsent(relation.source(), name ->
                    store.upsertNode(tenantId, kbId, name, "CONCEPT"));
            GraphNode target = nodes.computeIfAbsent(relation.target(), name ->
                    store.upsertNode(tenantId, kbId, name, "CONCEPT"));
            store.upsertEdge(tenantId, kbId, source.id(), target.id(), relation.type(), 1.0,
                    sourceChunkId);
            relations++;
        }
        return new int[]{nodes.size(), relations};
    }

    private List<GraphSnippet> snippets(String tenantId, Iterable<GraphEdge> edges,
                                        Map<String, String> nodeNames) {
        Map<String, String> chunkNodes = new LinkedHashMap<>();
        for (GraphEdge edge : edges) {
            if (edge.sourceChunkId() != null && !edge.sourceChunkId().isBlank()) {
                chunkNodes.putIfAbsent(edge.sourceChunkId(),
                        nodeNames.getOrDefault(edge.sourceId(), ""));
            }
        }
        Set<String> chunkIds = chunkNodes.keySet();
        if (chunkIds.isEmpty()) {
            return List.of();
        }
        List<KbChunkEntity> chunks = chunkRepository.findByTenantIdAndIdIn(tenantId, chunkIds);
        return chunks.stream()
                .filter(Objects::nonNull)
                .limit(MAX_SNIPPETS)
                .map(chunk -> new GraphSnippet(chunk.getId(), chunk.getDocumentId(),
                        truncate(chunk.getContent()), chunkNodes.getOrDefault(chunk.getId(), "")))
                .toList();
    }

    private void requireKb(String tenantId, String kbId) {
        kbRepository.findByIdAndTenantId(kbId, tenantId)
                .orElseThrow(() -> ApiException.notFound("知识库不存在"));
    }

    private static GraphNodeView toNodeView(GraphNode node) {
        return new GraphNodeView(node.id(), node.name(), node.type(), node.properties());
    }

    private static GraphEdgeView toEdgeView(GraphEdge edge, Map<String, String> nodeNames) {
        return new GraphEdgeView(edge.id(), edge.sourceId(), edge.targetId(),
                nodeNames.getOrDefault(edge.sourceId(), ""),
                nodeNames.getOrDefault(edge.targetId(), ""), edge.type(), edge.weight(),
                edge.sourceChunkId());
    }

    private static String truncate(String content) {
        if (content == null) {
            return "";
        }
        return content.length() <= SNIPPET_LENGTH ? content
                : content.substring(0, SNIPPET_LENGTH) + "...";
    }
}
