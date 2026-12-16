package com.oneai.graph.query;

import com.oneai.contract.graph.GraphDtos.GraphSlice;
import java.util.Collection;

/**
 * 图查询引擎：从种子实例出发做多跳邻域扩展。
 *
 * <p>两种实现：关系型邻接表遍历（默认，无需外部依赖）与 Neo4j Cypher（配置
 * {@code oneai.graph.engine=neo4j} 后启用）。上层只依赖本接口，切换不影响业务代码。</p>
 */
public interface GraphQueryEngine {

    /**
     * 从种子实例扩展出 N 跳子图。
     *
     * @param seedIds   种子实例 ID
     * @param maxHops   最大跳数，1-5
     * @param nodeLimit 节点上限，达到后截断
     */
    GraphSlice expand(String tenantId, String spaceId, Collection<String> seedIds, int maxHops, int nodeLimit);

    /** 引擎标识，用于诊断接口展示当前生效的实现。 */
    String engineName();
}
