package com.oneai.graph.cypher;

import java.util.List;
import java.util.Map;

/**
 * Cypher 执行器：把已通过 {@link CypherGuard} 校验的只读语句跑出结果集。
 *
 * <p>两种实现对应两种图引擎：Neo4j 走真实 Cypher；关系型引擎没有 Cypher 解释器，
 * 由 {@link RelationalCypherRunner} 解析受限子集后在邻接表上执行，保证本地无图库时功能可用。</p>
 */
public interface CypherRunner {

    /** 引擎标识：neo4j / relational。 */
    String engine();

    /**
     * 执行只读查询。
     *
     * @param params 至少包含 tenantId 与 spaceId
     */
    List<Map<String, Object>> run(String tenantId, String spaceId, String cypher, Map<String, Object> params);
}
