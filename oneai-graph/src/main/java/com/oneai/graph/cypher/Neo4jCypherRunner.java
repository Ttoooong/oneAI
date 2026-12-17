package com.oneai.graph.cypher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Record;
import org.neo4j.driver.Session;
import org.neo4j.driver.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Neo4j 上的 Cypher 执行器。只在 {@code oneai.graph.engine=neo4j} 时装配。
 */
@Component
@ConditionalOnProperty(name = "oneai.graph.engine", havingValue = "neo4j")
public class Neo4jCypherRunner implements CypherRunner {

    private static final int MAX_ROWS = 500;

    private final Driver driver;

    public Neo4jCypherRunner(Driver driver) {
        this.driver = driver;
    }

    @Override
    public String engine() {
        return "neo4j";
    }

    @Override
    public List<Map<String, Object>> run(String tenantId, String spaceId, String cypher,
                                         Map<String, Object> params) {
        try (Session session = driver.session()) {
            List<Record> records = session.executeRead(tx -> tx.run(cypher, params).list());
            List<Map<String, Object>> rows = new ArrayList<>(records.size());
            for (Record record : records) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (String key : record.keys()) {
                    Value value = record.get(key);
                    row.put(key, value.isNull() ? null : sanitize(value.asObject()));
                }
                rows.add(row);
                if (rows.size() >= MAX_ROWS) {
                    break;
                }
            }
            return rows;
        }
    }

    /** 把图库对象转成可 JSON 序列化的普通结构。 */
    private Object sanitize(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof org.neo4j.driver.types.MapAccessor accessor) {
            Map<String, Object> map = new LinkedHashMap<>();
            accessor.asMap().forEach((key, item) -> map.put(key, sanitize(item)));
            return map;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> list = new ArrayList<>();
            iterable.forEach(item -> list.add(sanitize(item)));
            return list;
        }
        if (value instanceof Number || value instanceof String || value instanceof Boolean) {
            return value;
        }
        return String.valueOf(value);
    }
}
