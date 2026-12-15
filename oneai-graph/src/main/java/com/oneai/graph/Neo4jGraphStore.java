package com.oneai.graph;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Neo4j 实现：通过事务 HTTP 接口执行 Cypher，不引入额外驱动依赖。
 *
 * <p>启用方式：{@code oneai.graph.store=neo4j}，并配置 {@code oneai.graph.neo4j.*}。
 * 关系与节点都带租户与知识库属性，查询条件始终包含二者，保证隔离。
 */
@Component
@ConditionalOnProperty(name = "oneai.graph.store", havingValue = "neo4j")
public class Neo4jGraphStore implements GraphStore {

    private static final Logger log = LoggerFactory.getLogger(Neo4jGraphStore.class);
    private static final String NODE_LABEL = "OneAiEntity";
    private static final String REL_TYPE = "ONEAI_REL";

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String endpoint;
    private final String authorization;

    public Neo4jGraphStore(ObjectMapper objectMapper,
                           @Value("${oneai.graph.neo4j.url:http://localhost:7474}") String url,
                           @Value("${oneai.graph.neo4j.database:neo4j}") String database,
                           @Value("${oneai.graph.neo4j.username:neo4j}") String username,
                           @Value("${oneai.graph.neo4j.password:}") String password) {
        this.objectMapper = objectMapper;
        String base = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        this.endpoint = base + "/db/" + database + "/tx/commit";
        this.authorization = "Basic " + Base64.getEncoder().encodeToString(
                (username + ":" + password).getBytes(StandardCharsets.UTF_8));
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public GraphNode upsertNode(String tenantId, String kbId, String name, String type) {
        Map<String, Object> params = Map.of("tenantId", tenantId, "kbId", kbId, "name", name,
                "id", UUID.randomUUID().toString(), "type", type,
                "createdAt", Instant.now().toString());
        List<Map<String, Object>> rows = query("""
                MERGE (n:%s {tenantId: $tenantId, kbId: $kbId, name: $name})
                ON CREATE SET n.id = $id, n.type = $type, n.createdAt = $createdAt
                RETURN n.id AS id, n.name AS name, n.type AS type
                """.formatted(NODE_LABEL), params);
        return rowToNode(tenantId, kbId, rows.isEmpty() ? params : rows.get(0));
    }

    @Override
    public GraphEdge upsertEdge(String tenantId, String kbId, String sourceId, String targetId,
                                String type, double weight, String sourceChunkId) {
        Map<String, Object> params = Map.of("tenantId", tenantId, "kbId", kbId,
                "sourceId", sourceId, "targetId", targetId, "type", type,
                "weight", weight, "sourceChunkId", sourceChunkId == null ? "" : sourceChunkId,
                "id", UUID.randomUUID().toString());
        List<Map<String, Object>> rows = query("""
                MATCH (a:%s {tenantId: $tenantId, kbId: $kbId, id: $sourceId})
                MATCH (b:%s {tenantId: $tenantId, kbId: $kbId, id: $targetId})
                MERGE (a)-[r:%s {tenantId: $tenantId, kbId: $kbId, type: $type}]->(b)
                ON CREATE SET r.id = $id
                SET r.weight = $weight, r.sourceChunkId = $sourceChunkId
                RETURN r.id AS id
                """.formatted(NODE_LABEL, NODE_LABEL, REL_TYPE), params);
        String id = rows.isEmpty() ? String.valueOf(params.get("id"))
                : String.valueOf(rows.get(0).get("id"));
        return new GraphEdge(id, tenantId, kbId, sourceId, targetId, type, weight, sourceChunkId);
    }

    @Override
    public List<GraphNode> findNodesByName(String tenantId, String kbId, Collection<String> names) {
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        return query("""
                MATCH (n:%s {tenantId: $tenantId, kbId: $kbId})
                WHERE n.name IN $names
                RETURN n.id AS id, n.name AS name, n.type AS type
                """.formatted(NODE_LABEL), Map.of("tenantId", tenantId, "kbId", kbId,
                "names", new ArrayList<>(names))).stream()
                .map(row -> rowToNode(tenantId, kbId, row)).toList();
    }

    @Override
    public List<GraphNode> nodesByIds(String tenantId, Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return query("""
                MATCH (n:%s {tenantId: $tenantId})
                WHERE n.id IN $ids
                RETURN n.id AS id, n.name AS name, n.type AS type
                """.formatted(NODE_LABEL), Map.of("tenantId", tenantId,
                "ids", new ArrayList<>(ids))).stream()
                .map(row -> rowToNode(tenantId, null, row)).toList();
    }

    @Override
    public List<GraphNode> listNodes(String tenantId, String kbId) {
        return query("""
                MATCH (n:%s {tenantId: $tenantId, kbId: $kbId})
                RETURN n.id AS id, n.name AS name, n.type AS type
                """.formatted(NODE_LABEL), Map.of("tenantId", tenantId, "kbId", kbId)).stream()
                .map(row -> rowToNode(tenantId, kbId, row)).toList();
    }

    @Override
    public List<GraphEdge> listEdges(String tenantId, String kbId) {
        return query("""
                MATCH (a:%s {tenantId: $tenantId, kbId: $kbId})-[r:%s]->(b:%s {tenantId: $tenantId, kbId: $kbId})
                RETURN r.id AS id, a.id AS sourceId, b.id AS targetId, r.type AS type,
                       r.weight AS weight, r.sourceChunkId AS sourceChunkId
                """.formatted(NODE_LABEL, REL_TYPE, NODE_LABEL),
                Map.of("tenantId", tenantId, "kbId", kbId)).stream()
                .map(row -> rowToEdge(tenantId, kbId, row)).toList();
    }

    @Override
    public List<GraphEdge> edgesFrom(String tenantId, String kbId, Collection<String> nodeIds) {
        if (nodeIds == null || nodeIds.isEmpty()) {
            return List.of();
        }
        return query("""
                MATCH (a:%s {tenantId: $tenantId, kbId: $kbId})-[r:%s]->(b:%s {tenantId: $tenantId, kbId: $kbId})
                WHERE a.id IN $ids OR b.id IN $ids
                RETURN r.id AS id, a.id AS sourceId, b.id AS targetId, r.type AS type,
                       r.weight AS weight, r.sourceChunkId AS sourceChunkId
                """.formatted(NODE_LABEL, REL_TYPE, NODE_LABEL), Map.of("tenantId", tenantId,
                "kbId", kbId, "ids", new ArrayList<>(nodeIds))).stream()
                .map(row -> rowToEdge(tenantId, kbId, row)).toList();
    }

    @Override
    public long countNodes(String tenantId, String kbId) {
        List<Map<String, Object>> rows = query(
                "MATCH (n:%s {tenantId: $tenantId, kbId: $kbId}) RETURN count(n) AS c"
                        .formatted(NODE_LABEL), Map.of("tenantId", tenantId, "kbId", kbId));
        return rows.isEmpty() ? 0 : asLong(rows.get(0).get("c"));
    }

    @Override
    public long countEdges(String tenantId, String kbId) {
        List<Map<String, Object>> rows = query(
                "MATCH ()-[r:%s {tenantId: $tenantId, kbId: $kbId}]->() RETURN count(r) AS c"
                        .formatted(REL_TYPE), Map.of("tenantId", tenantId, "kbId", kbId));
        return rows.isEmpty() ? 0 : asLong(rows.get(0).get("c"));
    }

    @Override
    public void deleteByKb(String tenantId, String kbId) {
        query("MATCH ()-[r:%s {tenantId: $tenantId, kbId: $kbId}]->() DELETE r"
                .formatted(REL_TYPE), Map.of("tenantId", tenantId, "kbId", kbId));
        query("MATCH (n:%s {tenantId: $tenantId, kbId: $kbId}) DETACH DELETE n"
                .formatted(NODE_LABEL), Map.of("tenantId", tenantId, "kbId", kbId));
    }

    /** 执行单条 Cypher，返回每行的列名 → 值。 */
    private List<Map<String, Object>> query(String statement, Map<String, Object> parameters) {
        try {
            ObjectNode body = objectMapper.createObjectNode();
            ArrayNode statements = body.putArray("statements");
            ObjectNode item = statements.addObject();
            item.put("statement", statement);
            item.set("parameters", objectMapper.valueToTree(parameters));

            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .header("Authorization", authorization)
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(),
                            StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException("Neo4j 返回 HTTP " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode errors = root.path("errors");
            if (errors.isArray() && !errors.isEmpty()) {
                throw new IllegalStateException("Neo4j 执行失败：" + errors.get(0).path("message").asText());
            }
            JsonNode result = root.path("results").path(0);
            List<String> columns = new ArrayList<>();
            for (JsonNode column : result.path("columns")) {
                columns.add(column.asText());
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            for (JsonNode data : result.path("data")) {
                JsonNode row = data.path("row");
                Map<String, Object> values = new LinkedHashMap<>();
                for (int i = 0; i < columns.size() && i < row.size(); i++) {
                    values.put(columns.get(i), objectMapper.convertValue(row.get(i), Object.class));
                }
                rows.add(values);
            }
            return rows;
        } catch (Exception ex) {
            log.warn("Neo4j 查询失败：{}", ex.getMessage());
            throw new IllegalStateException("Neo4j 不可用：" + ex.getMessage(), ex);
        }
    }

    private static GraphNode rowToNode(String tenantId, String kbId, Map<String, Object> row) {
        return new GraphNode(String.valueOf(row.getOrDefault("id", UUID.randomUUID().toString())),
                tenantId, kbId, String.valueOf(row.getOrDefault("name", "")),
                String.valueOf(row.getOrDefault("type", "ENTITY")), Map.of());
    }

    private static GraphEdge rowToEdge(String tenantId, String kbId, Map<String, Object> row) {
        return new GraphEdge(String.valueOf(row.getOrDefault("id", "")), tenantId, kbId,
                String.valueOf(row.getOrDefault("sourceId", "")),
                String.valueOf(row.getOrDefault("targetId", "")),
                String.valueOf(row.getOrDefault("type", "RELATED_TO")),
                row.get("weight") instanceof Number number ? number.doubleValue() : 1.0,
                row.get("sourceChunkId") == null ? null : String.valueOf(row.get("sourceChunkId")));
    }

    private static long asLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }
}
