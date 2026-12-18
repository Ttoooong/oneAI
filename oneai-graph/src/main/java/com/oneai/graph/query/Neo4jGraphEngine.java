package com.oneai.graph.query;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.contract.graph.GraphDtos.GraphEdge;
import com.oneai.contract.graph.GraphDtos.GraphNode;
import com.oneai.contract.graph.GraphDtos.GraphSlice;
import com.oneai.dal.entity.OntologyEdgeEntity;
import com.oneai.dal.entity.OntologyInstanceEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyTypeRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.types.Node;
import org.neo4j.driver.types.Path;
import org.neo4j.driver.types.Relationship;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Neo4j 图查询与索引实现。
 *
 * <p>把实例同步为 {@code :OntologyInstance} 节点、关系同步为 {@code :REL} 边，
 * 多跳查询交给 Cypher 的变长路径匹配，避免逐跳往返数据库。</p>
 *
 * <p>关系库仍是权威数据源，本实现只做图查询加速；写入失败只记录日志，不影响主流程。</p>
 */
@Component
@ConditionalOnProperty(name = "oneai.graph.engine", havingValue = "neo4j")
public class Neo4jGraphEngine implements GraphQueryEngine, GraphIndexer {

    private static final int MAX_HOPS = 5;

    private final Driver driver;
    private final OntologyTypeRepository typeRepository;
    private final ObjectMapper objectMapper;

    public Neo4jGraphEngine(Driver driver,
                            OntologyTypeRepository typeRepository,
                            ObjectMapper objectMapper) {
        this.driver = driver;
        this.typeRepository = typeRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public String engineName() {
        return "neo4j";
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

        // 跳数是整数且已钳制在 1-5，拼接安全
        String cypher = """
                MATCH p=(s:OntologyInstance)-[*1..%d]-(n:OntologyInstance)
                WHERE s.id IN $seedIds
                  AND s.tenantId = $tenantId AND s.spaceId = $spaceId
                  AND n.tenantId = $tenantId AND n.spaceId = $spaceId
                RETURN p
                LIMIT $limit
                """.formatted(hops);

        Map<String, Object> params = Map.of(
                "seedIds", List.copyOf(seedIds),
                "tenantId", tenantId,
                "spaceId", spaceId,
                "limit", limit);

        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        Map<String, GraphEdge> edges = new LinkedHashMap<>();
        boolean truncated = false;

        try (Session session = driver.session()) {
            List<Path> paths = session.executeRead(tx -> tx.run(cypher, params)
                    .list(record -> record.get("p").asPath()));

            for (Path path : paths) {
                for (Node node : path.nodes()) {
                    String id = node.get("id").asString("");
                    if (id.isEmpty() || nodes.containsKey(id)) {
                        continue;
                    }
                    String typeId = node.get("typeId").asString("");
                    OntologyTypeEntity type = typeMap.get(typeId);
                    int hop = seedIds.contains(id) ? 0 : 1;
                    nodes.put(id, new GraphNode(
                            id,
                            typeId,
                            type == null ? "" : type.getApiName(),
                            type == null ? "" : type.getDisplayName(),
                            node.get("title").asString(""),
                            node.get("businessKey").asString(""),
                            hop,
                            parseProperties(node.get("propertiesJson").asString(""))));
                }
                for (Relationship rel : path.relationships()) {
                    String id = rel.get("id").asString("");
                    if (id.isEmpty() || edges.containsKey(id)) {
                        continue;
                    }
                    String relationTypeId = rel.get("relationTypeId").asString("");
                    OntologyTypeEntity type = typeMap.get(relationTypeId);
                    edges.put(id, new GraphEdge(
                            id,
                            relationTypeId,
                            type == null ? "" : type.getDisplayName(),
                            rel.get("fromId").asString(""),
                            rel.get("toId").asString(""),
                            true));
                }
            }
        } catch (Exception e) {
            // 图库不可用时退回空结果，由上层决定是否降级到关系型引擎
            return new GraphSlice(List.of(), List.of(), List.of(), false);
        }

        if (nodes.size() >= limit) {
            truncated = true;
        }
        return new GraphSlice(new ArrayList<>(nodes.values()), new ArrayList<>(edges.values()),
                List.copyOf(seedIds), truncated);
    }

    // ---------- 索引写入 ----------

    @Override
    public void upsertInstance(OntologyInstanceEntity entity) {
        String cypher = """
                MERGE (n:OntologyInstance {id: $id})
                SET n.tenantId = $tenantId, n.spaceId = $spaceId, n.typeId = $typeId,
                    n.title = $title, n.businessKey = $businessKey,
                    n.propertiesJson = $propertiesJson, n.searchText = $searchText
                """;
        Map<String, Object> params = Map.of(
                "id", entity.getId(),
                "tenantId", entity.getTenantId(),
                "spaceId", entity.getSpaceId(),
                "typeId", entity.getTypeId(),
                "title", nullSafe(entity.getTitle()),
                "businessKey", nullSafe(entity.getBusinessKey()),
                "propertiesJson", nullSafe(entity.getPropertiesJson()),
                "searchText", nullSafe(entity.getSearchText()));
        run(cypher, params);
    }

    @Override
    public void upsertEdge(OntologyEdgeEntity edge) {
        String cypher = """
                MATCH (a:OntologyInstance {id: $fromId})
                MATCH (b:OntologyInstance {id: $toId})
                MERGE (a)-[r:REL {id: $id}]->(b)
                SET r.tenantId = $tenantId, r.spaceId = $spaceId,
                    r.relationTypeId = $relationTypeId, r.fromId = $fromId, r.toId = $toId
                """;
        Map<String, Object> params = Map.of(
                "id", edge.getId(),
                "tenantId", edge.getTenantId(),
                "spaceId", edge.getSpaceId(),
                "relationTypeId", edge.getRelationTypeId(),
                "fromId", edge.getFromId(),
                "toId", edge.getToId());
        run(cypher, params);
    }

    @Override
    public void deleteInstance(String tenantId, String spaceId, String instanceId) {
        // 必须带上租户与空间条件：否则删除的是全库中同 id 的节点
        run("MATCH (n:OntologyInstance {id: $id}) "
                        + "WHERE n.tenantId = $tenantId AND n.spaceId = $spaceId "
                        + "DETACH DELETE n",
                Map.of("id", instanceId, "tenantId", tenantId, "spaceId", spaceId));
    }

    @Override
    public void deleteEdgesOfType(String tenantId, String spaceId, String relationTypeId) {
        // 两端都限定租户与空间，避免删掉其他租户同类型的关系
        run("MATCH (a:OntologyInstance)-[r:REL {relationTypeId: $relationTypeId}]->(b:OntologyInstance) "
                        + "WHERE a.tenantId = $tenantId AND a.spaceId = $spaceId "
                        + "AND b.tenantId = $tenantId AND b.spaceId = $spaceId "
                        + "DELETE r",
                Map.of("relationTypeId", relationTypeId, "tenantId", tenantId, "spaceId", spaceId));
    }

    @Override
    public void deleteEdgesOfInstance(String tenantId, String spaceId, String instanceId) {
        run("MATCH (a:OntologyInstance {id: $id})-[r:REL]->(b:OntologyInstance) "
                        + "WHERE a.tenantId = $tenantId AND a.spaceId = $spaceId "
                        + "AND b.tenantId = $tenantId AND b.spaceId = $spaceId "
                        + "DELETE r",
                Map.of("id", instanceId, "tenantId", tenantId, "spaceId", spaceId));
    }

    @Override
    public void deleteSpace(String tenantId, String spaceId) {
        run("MATCH (n:OntologyInstance) WHERE n.tenantId = $tenantId AND n.spaceId = $spaceId "
                        + "DETACH DELETE n",
                Map.of("tenantId", tenantId, "spaceId", spaceId));
    }

    @Override
    public long countNodes(String tenantId, String spaceId) {
        return queryLong("MATCH (n:OntologyInstance) WHERE n.tenantId = $tenantId AND n.spaceId = $spaceId "
                        + "RETURN count(n) AS c",
                Map.of("tenantId", tenantId, "spaceId", spaceId));
    }

    @Override
    public long countEdges(String tenantId, String spaceId) {
        return queryLong("MATCH (a:OntologyInstance)-[r:REL]->(b:OntologyInstance) "
                        + "WHERE a.tenantId = $tenantId AND a.spaceId = $spaceId "
                        + "AND b.tenantId = $tenantId AND b.spaceId = $spaceId "
                        + "RETURN count(r) AS c",
                Map.of("tenantId", tenantId, "spaceId", spaceId));
    }

    /** 读取单个计数；图库不可用时返回 -1，由上层标记为不一致。 */
    private long queryLong(String cypher, Map<String, Object> params) {
        try (Session session = driver.session()) {
            return session.executeRead(tx -> tx.run(cypher, params).single().get("c").asLong());
        } catch (Exception e) {
            return -1;
        }
    }

    private void run(String cypher, Map<String, Object> params) {
        try (Session session = driver.session()) {
            session.executeWrite(tx -> {
                tx.run(cypher, params).consume();
                return null;
            });
        } catch (Exception e) {
            // 索引失败不影响主流程，关系库仍是权威数据
        }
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

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }
}
