package com.oneai.graph;

/**
 * 图谱关系（领域对象）。
 */
public record GraphEdge(String id, String tenantId, String kbId, String sourceId, String targetId,
                        String type, double weight, String sourceChunkId) {
}
