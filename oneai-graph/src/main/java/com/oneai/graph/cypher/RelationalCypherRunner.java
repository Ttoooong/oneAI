package com.oneai.graph.cypher;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.dal.entity.OntologyEdgeEntity;
import com.oneai.dal.entity.OntologyInstanceEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyEdgeRepository;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * 关系型引擎上的受限 Cypher 执行器。
 *
 * <p>本地没有 Neo4j 时，Text2Cypher 仍然要能用。这里不实现完整 Cypher，
 * 而是只解析提示词里约定的两种规范形态，在关系库的邻接表上跑：</p>
 *
 * <pre>
 * MATCH (n:OntologyInstance) WHERE ... RETURN ... LIMIT n            -- 单点过滤
 * MATCH (a:OntologyInstance)-[:REL*1..3]->(b:OntologyInstance)
 *       WHERE ... RETURN ... LIMIT n                                  -- 多跳路径
 * </pre>
 *
 * <p>解析失败会明确报错并提示切换到 Neo4j 引擎，而不是静默返回空结果。</p>
 */
@Component
public class RelationalCypherRunner implements CypherRunner {

    private static final int MAX_SEEDS = 200;
    private static final int MAX_ROWS = 500;
    private static final int MAX_INSTANCES = 5000;
    private static final int MAX_HOPS = 3;

    private static final Pattern NODE = Pattern.compile("\\(\\s*([A-Za-z_]\\w*)?\\s*:\\s*OntologyInstance\\s*\\)");
    private static final Pattern REL = Pattern.compile(
            "\\)\\s*(-|<)-?\\s*\\[([^\\]]*)\\]\\s*-?\\s*(->|-)?\\s*\\(");
    private static final Pattern HOP = Pattern.compile("\\*\\s*(\\d+)?\\s*\\.\\.\\s*(\\d+)");
    private static final Pattern COND = Pattern.compile(
            "^([A-Za-z_]\\w*)\\.(\\w+)\\s*(CONTAINS|STARTS WITH|ENDS WITH|<>|!=|>=|<=|=|>|<)\\s*(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PROJECTION = Pattern.compile(
            "^([A-Za-z_]\\w*)(?:\\.(\\w+))?(?:\\s+AS\\s+([A-Za-z0-9_\\u4e00-\\u9fa5]+))?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LIMIT = Pattern.compile("\\bLIMIT\\s+(\\d+)", Pattern.CASE_INSENSITIVE);

    private final OntologyInstanceRepository instanceRepository;
    private final OntologyEdgeRepository edgeRepository;
    private final OntologyTypeRepository typeRepository;
    private final ObjectMapper objectMapper;

    public RelationalCypherRunner(OntologyInstanceRepository instanceRepository,
                                  OntologyEdgeRepository edgeRepository,
                                  OntologyTypeRepository typeRepository,
                                  ObjectMapper objectMapper) {
        this.instanceRepository = instanceRepository;
        this.edgeRepository = edgeRepository;
        this.typeRepository = typeRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public String engine() {
        return "relational";
    }

    // ---------- 解析结果 ----------

    private record Condition(String var, String field, String op, Object value) {
    }

    private record Projection(String var, String field, String alias) {
    }

    private record ParsedQuery(List<String> vars, boolean hasRelation, boolean forward, boolean undirected,
                               int maxHops, List<Condition> conditions, List<Projection> projections,
                               boolean countOnly, int limit) {
    }

    @Override
    public List<Map<String, Object>> run(String tenantId, String spaceId, String cypher,
                                         Map<String, Object> params) {
        ParsedQuery query = parse(cypher, params);

        Map<String, NodeData> nodes = loadNodes(tenantId, spaceId);
        if (query.hasRelation()) {
            return runPath(tenantId, spaceId, query, nodes);
        }
        return runSingle(query, nodes);
    }

    private List<Map<String, Object>> runSingle(ParsedQuery query, Map<String, NodeData> nodes) {
        String var = query.vars().get(0);
        List<NodeData> matched = new ArrayList<>();
        for (NodeData node : nodes.values()) {
            if (matches(node, var, query.conditions())) {
                matched.add(node);
                if (matched.size() >= query.limit()) {
                    break;
                }
            }
        }
        if (query.countOnly()) {
            return List.of(Map.of("count", matched.size()));
        }
        List<Map<String, Object>> rows = new ArrayList<>(matched.size());
        for (NodeData node : matched) {
            rows.add(project(query.projections(), Map.of(var, node)));
        }
        return rows;
    }

    private List<Map<String, Object>> runPath(String tenantId, String spaceId, ParsedQuery query,
                                              Map<String, NodeData> nodes) {
        Map<String, List<OntologyEdgeEntity>> outgoing = new LinkedHashMap<>();
        Map<String, List<OntologyEdgeEntity>> incoming = new LinkedHashMap<>();
        for (OntologyEdgeEntity edge : edgeRepository.findByTenantIdAndSpaceId(tenantId, spaceId)) {
            outgoing.computeIfAbsent(edge.getFromId(), key -> new ArrayList<>()).add(edge);
            incoming.computeIfAbsent(edge.getToId(), key -> new ArrayList<>()).add(edge);
        }

        String fromVar = query.vars().get(0);
        String toVar = query.vars().get(1);

        List<NodeData> seeds = new ArrayList<>();
        for (NodeData node : nodes.values()) {
            if (matches(node, fromVar, query.conditions())) {
                seeds.add(node);
                if (seeds.size() >= MAX_SEEDS) {
                    break;
                }
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (NodeData seed : seeds) {
            Deque<HopNode> queue = new ArrayDeque<>();
            queue.add(new HopNode(seed.id(), 0));
            Set<String> visited = new LinkedHashSet<>();
            visited.add(seed.id());
            while (!queue.isEmpty()) {
                HopNode current = queue.poll();
                if (current.depth() >= query.maxHops()) {
                    continue;
                }
                List<String> nextIds = new ArrayList<>();
                if (!query.forward() || query.undirected()) {
                    for (OntologyEdgeEntity edge : incoming.getOrDefault(current.id(), List.of())) {
                        nextIds.add(edge.getFromId());
                    }
                }
                if (query.forward() || query.undirected()) {
                    for (OntologyEdgeEntity edge : outgoing.getOrDefault(current.id(), List.of())) {
                        nextIds.add(edge.getToId());
                    }
                }
                for (String nextId : nextIds) {
                    if (!visited.add(nextId)) {
                        continue;
                    }
                    queue.add(new HopNode(nextId, current.depth() + 1));
                    NodeData target = nodes.get(nextId);
                    if (target == null || !matches(target, toVar, query.conditions())) {
                        continue;
                    }
                    String key = seed.id() + "->" + target.id();
                    if (!seen.add(key)) {
                        continue;
                    }
                    if (query.countOnly()) {
                        continue;
                    }
                    Map<String, NodeData> bindings = new LinkedHashMap<>();
                    bindings.put(fromVar, seed);
                    bindings.put(toVar, target);
                    rows.add(project(query.projections(), bindings));
                    if (rows.size() >= query.limit()) {
                        return rows;
                    }
                }
            }
        }
        if (query.countOnly()) {
            return List.of(Map.of("count", seen.size()));
        }
        return rows;
    }

    private record HopNode(String id, int depth) {
    }

    private record NodeData(String id, String typeId, String typeApiName, String title,
                            String businessKey, Map<String, Object> properties) {
    }

    private Map<String, NodeData> loadNodes(String tenantId, String spaceId) {
        Map<String, OntologyTypeEntity> types = new LinkedHashMap<>();
        for (OntologyTypeEntity type : typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId)) {
            types.put(type.getId(), type);
        }
        Map<String, NodeData> nodes = new LinkedHashMap<>();
        for (OntologyInstanceEntity instance : instanceRepository
                .findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId,
                        PageRequest.of(0, MAX_INSTANCES))) {
            OntologyTypeEntity type = types.get(instance.getTypeId());
            nodes.put(instance.getId(), new NodeData(
                    instance.getId(),
                    instance.getTypeId(),
                    type == null ? "" : type.getApiName(),
                    instance.getTitle(),
                    instance.getBusinessKey(),
                    readProperties(instance.getPropertiesJson())));
        }
        return nodes;
    }

    private boolean matches(NodeData node, String var, List<Condition> conditions) {
        for (Condition condition : conditions) {
            // 租户与空间条件由执行器隐式满足，不参与逐行判断
            if (isScopeField(condition.field())) {
                continue;
            }
            if (!condition.var().equals(var)) {
                continue;
            }
            Object actual = field(node, condition.field());
            if (!compare(actual, condition.op(), condition.value())) {
                return false;
            }
        }
        return true;
    }

    private boolean isScopeField(String field) {
        return "tenantId".equals(field) || "spaceId".equals(field);
    }

    private Object field(NodeData node, String name) {
        return switch (name) {
            case "id" -> node.id();
            case "title" -> node.title();
            case "businessKey" -> node.businessKey();
            case "typeId" -> node.typeId();
            case "typeApiName" -> node.typeApiName();
            default -> node.properties().get(name);
        };
    }

    @SuppressWarnings("unchecked")
    private boolean compare(Object actual, String op, Object expected) {
        String operator = op.toUpperCase(Locale.ROOT);
        if (actual == null) {
            return false;
        }
        String left = String.valueOf(actual);
        String right = String.valueOf(expected);
        switch (operator) {
            case "CONTAINS":
                return left.contains(right);
            case "STARTS WITH":
                return left.startsWith(right);
            case "ENDS WITH":
                return left.endsWith(right);
            case "=":
                return left.equals(right) || numericEquals(actual, expected);
            case "<>":
            case "!=":
                return !left.equals(right) && !numericEquals(actual, expected);
            case ">":
                return numeric(actual) > numeric(expected);
            case "<":
                return numeric(actual) < numeric(expected);
            case ">=":
                return numeric(actual) >= numeric(expected);
            case "<=":
                return numeric(actual) <= numeric(expected);
            default:
                return false;
        }
    }

    private boolean numericEquals(Object left, Object right) {
        Double a = toDouble(left);
        Double b = toDouble(right);
        return a != null && b != null && a.doubleValue() == b.doubleValue();
    }

    private double numeric(Object value) {
        Double result = toDouble(value);
        return result == null ? Double.NEGATIVE_INFINITY : result;
    }

    private Double toDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Map<String, Object> project(List<Projection> projections, Map<String, NodeData> bindings) {
        Map<String, Object> row = new LinkedHashMap<>();
        for (Projection projection : projections) {
            NodeData node = bindings.get(projection.var());
            if (node == null) {
                continue;
            }
            String key = projection.alias() != null && !projection.alias().isBlank()
                    ? projection.alias()
                    : (projection.field() == null ? projection.var() : projection.var() + "." + projection.field());
            Object value = projection.field() == null ? node.title() : field(node, projection.field());
            row.put(key, value);
        }
        return row;
    }

    // ---------- 语法解析 ----------

    private ParsedQuery parse(String cypher, Map<String, Object> params) {
        String normalized = cypher.replaceAll("\\s+", " ").trim();
        String upper = normalized.toUpperCase(Locale.ROOT);

        int limit = 50;
        Matcher limitMatcher = LIMIT.matcher(normalized);
        if (limitMatcher.find()) {
            limit = Math.max(1, Math.min(MAX_ROWS, Integer.parseInt(limitMatcher.group(1))));
        }

        int matchIndex = upper.indexOf("MATCH");
        int whereIndex = upper.indexOf(" WHERE ");
        int returnIndex = upper.indexOf(" RETURN ");
        if (matchIndex < 0 || returnIndex < 0) {
            throw ApiException.validation("关系型引擎只支持 MATCH ... WHERE ... RETURN 的只读查询");
        }
        int matchEnd = whereIndex > matchIndex ? whereIndex : returnIndex;
        String matchClause = normalized.substring(matchIndex + "MATCH".length(), matchEnd).trim();
        String whereClause = whereIndex > 0
                ? normalized.substring(whereIndex + " WHERE ".length(),
                returnIndex > whereIndex ? returnIndex : normalized.length()).trim()
                : "";
        String returnClause = normalized.substring(returnIndex + " RETURN ".length()).trim();
        returnClause = LIMIT.matcher(returnClause).replaceAll("").trim();

        Matcher nodeMatcher = NODE.matcher(matchClause);
        List<String> vars = new ArrayList<>();
        while (nodeMatcher.find()) {
            String var = nodeMatcher.group(1);
            vars.add(var == null || var.isBlank() ? "n" + vars.size() : var);
        }
        if (vars.isEmpty()) {
            throw ApiException.validation("Cypher 缺少 (:OntologyInstance) 节点模式");
        }

        boolean hasRelation = matchClause.contains("]") && vars.size() >= 2;
        boolean forward = true;
        boolean undirected = false;
        int maxHops = 1;
        if (hasRelation) {
            Matcher relMatcher = REL.matcher(matchClause);
            if (relMatcher.find()) {
                String leftArrow = relMatcher.group(1);
                String rightArrow = relMatcher.group(3);
                if ("<".equals(leftArrow) && !"->".equals(rightArrow)) {
                    forward = false;
                } else if (!"->".equals(rightArrow)) {
                    undirected = true;
                }
                Matcher hopMatcher = HOP.matcher(relMatcher.group(2) == null ? "" : relMatcher.group(2));
                if (hopMatcher.find()) {
                    maxHops = Math.max(1, Math.min(MAX_HOPS, Integer.parseInt(hopMatcher.group(2))));
                }
            }
        }

        List<Condition> conditions = parseConditions(whereClause, params);

        boolean countOnly = returnClause.toLowerCase(Locale.ROOT).contains("count(");
        List<Projection> projections = countOnly
                ? List.of()
                : parseProjections(returnClause, vars);

        return new ParsedQuery(List.copyOf(vars), hasRelation, forward, undirected, maxHops,
                conditions, projections, countOnly, limit);
    }

    private List<Condition> parseConditions(String whereClause, Map<String, Object> params) {
        List<Condition> conditions = new ArrayList<>();
        if (whereClause == null || whereClause.isBlank()) {
            return conditions;
        }
        for (String part : splitAnd(whereClause)) {
            String expr = part.trim();
            if (expr.isEmpty() || expr.equalsIgnoreCase("DISTINCT")) {
                continue;
            }
            Matcher matcher = COND.matcher(expr);
            if (!matcher.matches()) {
                // 无法识别的条件直接拒绝，避免"看起来过滤了其实没过滤"
                throw ApiException.validation("关系型引擎无法解析过滤条件：" + expr
                        + "（如需完整 Cypher 请切换 oneai.graph.engine=neo4j）");
            }
            String var = matcher.group(1);
            String field = matcher.group(2);
            String op = matcher.group(3).toUpperCase(Locale.ROOT);
            Object value = literal(matcher.group(4).trim(), params);
            conditions.add(new Condition(var, field, op, value));
        }
        return conditions;
    }

    private List<String> splitAnd(String whereClause) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingle = false;
        boolean inDouble = false;
        String upper = whereClause.toUpperCase(Locale.ROOT);
        for (int i = 0; i < whereClause.length(); i++) {
            char c = whereClause.charAt(i);
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble;
            }
            if (!inSingle && !inDouble && upper.startsWith(" AND ", i)) {
                parts.add(current.toString());
                current.setLength(0);
                i += 3;
                continue;
            }
            current.append(c);
        }
        if (current.length() > 0) {
            parts.add(current.toString());
        }
        return parts;
    }

    private Object literal(String token, Map<String, Object> params) {
        if (token.startsWith("$")) {
            return params.get(token.substring(1));
        }
        if ((token.startsWith("'") && token.endsWith("'")) || (token.startsWith("\"") && token.endsWith("\""))) {
            return token.substring(1, token.length() - 1);
        }
        if ("TRUE".equalsIgnoreCase(token) || "FALSE".equalsIgnoreCase(token)) {
            return Boolean.parseBoolean(token);
        }
        return token;
    }

    private List<Projection> parseProjections(String returnClause, List<String> vars) {
        List<Projection> projections = new ArrayList<>();
        String cleaned = returnClause.replaceFirst("(?i)^\\s*DISTINCT\\s+", "");
        for (String raw : cleaned.split(",")) {
            String part = raw.trim();
            if (part.isEmpty()) {
                continue;
            }
            Matcher matcher = PROJECTION.matcher(part);
            if (!matcher.matches()) {
                throw ApiException.validation("关系型引擎无法解析返回字段：" + part
                        + "（如需完整 Cypher 请切换 oneai.graph.engine=neo4j）");
            }
            String var = matcher.group(1);
            String field = matcher.group(2);
            String alias = matcher.group(3);
            if (!vars.contains(var)) {
                throw ApiException.validation("返回字段引用了未定义的变量：" + var);
            }
            projections.add(new Projection(var, field, alias));
        }
        if (projections.isEmpty()) {
            for (String var : vars) {
                projections.add(new Projection(var, null, null));
            }
        }
        return projections;
    }

    private Map<String, Object> readProperties(String json) {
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
}
