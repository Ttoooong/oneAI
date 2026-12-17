package com.oneai.graph;

import com.oneai.contract.graph.GraphDtos.EntityVectorHit;
import com.oneai.contract.graph.GraphDtos.ExpandRequest;
import com.oneai.contract.graph.GraphDtos.GraphEdge;
import com.oneai.contract.graph.GraphDtos.GraphNode;
import com.oneai.contract.graph.GraphDtos.GraphSlice;
import com.oneai.contract.graph.GraphDtos.SearchHit;
import com.oneai.contract.graph.GraphDtos.SearchResponse;
import com.oneai.graph.model.GraphRagContext;
import com.oneai.graph.query.GraphQueryEngine;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 图查询与 GraphRAG：本体在检索链路上的入口。
 *
 * <p>GraphRAG 的价值在于补向量检索的短板：向量只能找"相似文本"，
 * 图能沿关系走多跳，回答"这个型号适配哪些电机"这类结构化问题。</p>
 *
 * <p>种子选择采用"关键词 + 语义向量"双通道：关键词保证精确命中，
 * 向量兜住"渗油 / 漏油"这类换说法的问题。两者结果合并去重后再多跳扩展。</p>
 */
@Service
public class OntologyGraphService {

    private static final int DEFAULT_HOPS = 2;
    private static final int DEFAULT_NODE_LIMIT = 80;
    private static final int SEED_LIMIT = 3;

    private final OntologyInstanceService instanceService;
    private final OntologyVectorService vectorService;
    private final OntologyTraceService traceService;
    private final GraphQueryEngine queryEngine;

    public OntologyGraphService(OntologyInstanceService instanceService,
                                OntologyVectorService vectorService,
                                OntologyTraceService traceService,
                                GraphQueryEngine queryEngine) {
        this.instanceService = instanceService;
        this.vectorService = vectorService;
        this.traceService = traceService;
        this.queryEngine = queryEngine;
    }

    public GraphSlice expand(String tenantId, String spaceId, ExpandRequest request) {
        List<String> seeds = request.seedIds() == null ? List.of() : request.seedIds();
        int hops = request.maxHops() == null ? DEFAULT_HOPS : request.maxHops();
        int limit = request.nodeLimit() == null ? DEFAULT_NODE_LIMIT : request.nodeLimit();
        return queryEngine.expand(tenantId, spaceId, seeds, hops, limit);
    }

    public String engineName() {
        return queryEngine.engineName();
    }

    /** 对话链路使用：来源标记为 CHAT。 */
    public GraphRagContext buildContext(String tenantId, String spaceId, String query,
                                        Integer maxHops, Integer nodeLimit) {
        return buildContext(tenantId, spaceId, query, maxHops, nodeLimit, "CHAT");
    }

    /**
     * 为一次提问构建本体上下文：先用查询词找种子实例，再扩展邻域并渲染成事实文本。
     *
     * @param origin 触发来源，写进推理轨迹，便于区分对话、工作流与手工查询
     */
    public GraphRagContext buildContext(String tenantId, String spaceId, String query,
                                        Integer maxHops, Integer nodeLimit, String origin) {
        if (query == null || query.isBlank()) {
            return GraphRagContext.empty();
        }
        long begin = System.currentTimeMillis();
        List<String> seedIds = resolveSeeds(tenantId, spaceId, query);
        if (seedIds.isEmpty()) {
            return GraphRagContext.empty();
        }

        int hops = maxHops == null ? DEFAULT_HOPS : Math.max(1, Math.min(5, maxHops));
        int limit = nodeLimit == null ? DEFAULT_NODE_LIMIT : nodeLimit;
        GraphSlice slice = queryEngine.expand(tenantId, spaceId, seedIds, hops, limit);
        if (slice.nodes().isEmpty()) {
            return GraphRagContext.empty();
        }

        Map<String, GraphNode> nodeMap = new LinkedHashMap<>();
        for (GraphNode node : slice.nodes()) {
            nodeMap.put(node.id(), node);
        }

        List<String> facts = new ArrayList<>();
        for (GraphEdge edge : slice.edges()) {
            GraphNode from = nodeMap.get(edge.fromId());
            GraphNode to = nodeMap.get(edge.toId());
            if (from == null || to == null) {
                continue;
            }
            String relationName = edge.relationDisplayName() == null || edge.relationDisplayName().isBlank()
                    ? "关联" : edge.relationDisplayName();
            facts.add(from.title() + " —" + relationName + "→ " + to.title());
        }

        StringBuilder text = new StringBuilder();
        text.append("【本体实体】\n");
        for (GraphNode node : slice.nodes()) {
            text.append("- ").append(node.title());
            if (node.typeDisplayName() != null && !node.typeDisplayName().isBlank()) {
                text.append("（").append(node.typeDisplayName()).append("）");
            }
            Map<String, Object> properties = node.properties();
            if (properties != null && !properties.isEmpty()) {
                List<String> pairs = new ArrayList<>();
                properties.forEach((key, value) -> {
                    if (value != null && !String.valueOf(value).isBlank()) {
                        pairs.add(key + "=" + value);
                    }
                });
                if (!pairs.isEmpty()) {
                    text.append("：").append(String.join("；", pairs));
                }
            }
            text.append('\n');
        }
        if (!facts.isEmpty()) {
            text.append("【本体关系】\n");
            for (String fact : facts) {
                text.append("- ").append(fact).append('\n');
            }
        }

        List<String> seedTitles = new ArrayList<>();
        for (GraphNode node : slice.nodes()) {
            if (node.hop() == 0) {
                seedTitles.add(node.title());
            }
        }
        GraphRagContext context = new GraphRagContext(true, seedTitles, slice, text.toString().trim(), facts, null);
        String traceId = traceService.record(tenantId, spaceId, query, origin, context,
                System.currentTimeMillis() - begin);
        return traceId == null ? context : new GraphRagContext(true, seedTitles, slice,
                text.toString().trim(), facts, traceId);
    }

    /**
     * 种子解析：关键词命中优先，不足时用实体向量检索补位。
     */
    private List<String> resolveSeeds(String tenantId, String spaceId, String query) {
        Set<String> seeds = new LinkedHashSet<>();
        try {
            SearchResponse search = instanceService.search(tenantId, spaceId, query, SEED_LIMIT * 2);
            search.hits().stream()
                    .filter(hit -> "INSTANCE".equals(hit.kind()))
                    .limit(SEED_LIMIT)
                    .forEach(hit -> seeds.add(hit.id()));
        } catch (Exception e) {
            // 关键词检索失败不阻断语义通道
        }
        if (seeds.size() < SEED_LIMIT) {
            try {
                List<EntityVectorHit> vectorHits = vectorService
                        .search(tenantId, spaceId, query, null, SEED_LIMIT).hits();
                for (EntityVectorHit hit : vectorHits) {
                    if (seeds.size() >= SEED_LIMIT) {
                        break;
                    }
                    seeds.add(hit.instanceId());
                }
            } catch (Exception e) {
                // 向量通道不可用时退化为纯关键词
            }
        }
        return List.copyOf(seeds);
    }
}
