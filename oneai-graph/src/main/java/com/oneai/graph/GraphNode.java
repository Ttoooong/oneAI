package com.oneai.graph;

import java.util.Map;

/**
 * 图谱节点（领域对象，与存储实现无关）。
 */
public record GraphNode(String id, String tenantId, String kbId, String name, String type,
                        Map<String, Object> properties) {
}
