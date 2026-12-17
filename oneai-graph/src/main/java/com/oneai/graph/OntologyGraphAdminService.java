package com.oneai.graph;

import com.oneai.contract.graph.GraphDtos.GraphHealthDto;
import com.oneai.contract.graph.GraphDtos.GraphRebuildResult;
import com.oneai.dal.entity.OntologyEdgeEntity;
import com.oneai.dal.entity.OntologyInstanceEntity;
import com.oneai.dal.repo.OntologyEdgeRepository;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.graph.query.GraphIndexer;
import com.oneai.graph.query.GraphQueryEngine;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 图引擎运维：一致性检查与索引重建。
 *
 * <p>关系库是权威数据源，Neo4j 只是查询加速镜像。镜像写入失败此前会被静默吞掉，
 * 时间长了两个引擎就会漂移，所以这里提供显式的"体检 + 重建"入口。</p>
 */
@Service
public class OntologyGraphAdminService {

    private static final Logger log = LoggerFactory.getLogger(OntologyGraphAdminService.class);

    private final OntologyInstanceRepository instanceRepository;
    private final OntologyEdgeRepository edgeRepository;
    private final GraphIndexer graphIndexer;
    private final GraphQueryEngine queryEngine;

    public OntologyGraphAdminService(OntologyInstanceRepository instanceRepository,
                                     OntologyEdgeRepository edgeRepository,
                                     GraphIndexer graphIndexer,
                                     GraphQueryEngine queryEngine) {
        this.instanceRepository = instanceRepository;
        this.edgeRepository = edgeRepository;
        this.graphIndexer = graphIndexer;
        this.queryEngine = queryEngine;
    }

    /**
     * 对比关系库与图库的数量。关系型引擎没有镜像，直接视为一致。
     */
    public GraphHealthDto health(String tenantId, String spaceId) {
        long instances = instanceRepository.countByTenantIdAndSpaceId(tenantId, spaceId);
        long edges = edgeRepository.countByTenantIdAndSpaceId(tenantId, spaceId);
        String engine = queryEngine.engineName();
        List<String> warnings = new ArrayList<>();

        long graphNodes = graphIndexer.countNodes(tenantId, spaceId);
        long graphEdges = graphIndexer.countEdges(tenantId, spaceId);
        boolean relational = "relational".equalsIgnoreCase(engine);
        boolean consistent;
        if (relational) {
            consistent = true;
            warnings.add("当前为关系型引擎，直接读取实例表，无需镜像校验");
        } else if (graphNodes < 0 || graphEdges < 0) {
            consistent = false;
            warnings.add("无法读取图库计数，请检查 Neo4j 连接");
        } else {
            consistent = graphNodes == instances && graphEdges == edges;
            if (graphNodes != instances) {
                warnings.add("节点数量不一致：关系库 " + instances + " / 图库 " + graphNodes);
            }
            if (graphEdges != edges) {
                warnings.add("关系数量不一致：关系库 " + edges + " / 图库 " + graphEdges);
            }
        }
        return new GraphHealthDto(engine, instances, edges, graphNodes, graphEdges, consistent, warnings);
    }

    /**
     * 重建空间索引：清空图库镜像后按关系库全量重灌。
     *
     * <p>管理操作，数据量大时耗时较长，调用方应提示用户。</p>
     */
    public GraphRebuildResult rebuild(String tenantId, String spaceId) {
        long begin = System.currentTimeMillis();
        graphIndexer.deleteSpace(tenantId, spaceId);

        int instances = 0;
        for (OntologyInstanceEntity instance
                : instanceRepository.findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId)) {
            graphIndexer.upsertInstance(instance);
            instances++;
        }
        int edges = 0;
        for (OntologyEdgeEntity edge : edgeRepository.findByTenantIdAndSpaceId(tenantId, spaceId)) {
            graphIndexer.upsertEdge(edge);
            edges++;
        }
        long elapsed = System.currentTimeMillis() - begin;
        log.info("图索引重建完成 tenant={} space={} 节点={} 关系={} 耗时={}ms", tenantId, spaceId,
                instances, edges, elapsed);
        return new GraphRebuildResult(queryEngine.engineName(), instances, edges, elapsed);
    }
}
