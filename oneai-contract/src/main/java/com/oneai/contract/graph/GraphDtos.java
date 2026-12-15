package com.oneai.contract.graph;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * 知识图谱契约：节点、关系、抽取与图谱增强检索。
 */
public final class GraphDtos {

    public record GraphNodeView(String id, String name, String type,
                                Map<String, Object> properties) {
    }

    public record GraphEdgeView(String id, String sourceId, String targetId, String sourceName,
                                String targetName, String type, double weight,
                                String sourceChunkId) {
    }

    public record GraphView(List<GraphNodeView> nodes, List<GraphEdgeView> edges) {
    }

    public record GraphStatsView(long nodeCount, long edgeCount) {
    }

    /** 二选一：直接传文本，或指定知识库内文档做整篇抽取。 */
    public record IngestGraphRequest(@Size(max = 20000) String text, String documentId) {
    }

    public record GraphIngestView(int entities, int relations, long nodeCount, long edgeCount) {
    }

    public record GraphSearchRequest(@NotBlank @Size(max = 200) String query, Integer depth) {
    }

    /** 图谱增强检索命中的原文片段。 */
    public record GraphSnippet(String chunkId, String documentId, String content, String nodeName) {
    }

    public record GraphSearchView(String query, List<GraphNodeView> nodes,
                                  List<GraphEdgeView> edges, List<GraphSnippet> snippets) {
    }

    private GraphDtos() {
    }
}
