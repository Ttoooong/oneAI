package com.oneai.graph.cypher;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.CypherResponse;
import com.oneai.contract.graph.GraphDtos.PropertyDef;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import com.oneai.graph.OntologyTypeService;
import com.oneai.graph.model.TypeDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Text2Cypher：把自然语言问题翻成只读 Cypher 并执行。
 *
 * <p>链路刻意拆成四步，任何一步失败都能给出可读原因：
 * 本体 schema 摘要 → 模型生成 → {@link CypherGuard} 只读校验 → 引擎执行。
 * 模型只负责"翻译"，不负责"权限"，写操作在守卫处被硬拦截。</p>
 */
@Service
public class Text2CypherService {

    private static final Logger log = LoggerFactory.getLogger(Text2CypherService.class);

    private static final int MAX_TYPES_IN_PROMPT = 40;
    private static final int MAX_INSTANCE_SAMPLES = 3;
    private static final int DEFAULT_LIMIT = 50;

    private final ChatModel chatModel;
    private final OntologyTypeRepository typeRepository;
    private final OntologyInstanceRepository instanceRepository;
    private final List<CypherRunner> runners;
    private final String configuredEngine;
    private final ObjectMapper objectMapper;

    public Text2CypherService(ChatModel chatModel,
                              OntologyTypeRepository typeRepository,
                              OntologyInstanceRepository instanceRepository,
                              List<CypherRunner> runners,
                              @Value("${oneai.graph.engine:relational}") String configuredEngine,
                              ObjectMapper objectMapper) {
        this.chatModel = chatModel;
        this.typeRepository = typeRepository;
        this.instanceRepository = instanceRepository;
        this.runners = runners;
        this.configuredEngine = configuredEngine;
        this.objectMapper = objectMapper;
    }

    /**
     * 自然语言问图。
     *
     * @param question 用户问题；为空时退回直接执行 {@code cypher}
     */
    public CypherResponse ask(String tenantId, String spaceId, String question, String cypher, Integer limit) {
        int rowLimit = limit == null ? DEFAULT_LIMIT : Math.max(1, Math.min(200, limit));
        String sql;
        if (cypher != null && !cypher.isBlank()) {
            sql = CypherGuard.validate(cypher, rowLimit);
        } else {
            if (question == null || question.isBlank()) {
                throw ApiException.validation("请输入要查询的问题");
            }
            String schema = buildSchema(tenantId, spaceId);
            String generated = generate(question, schema, rowLimit);
            sql = CypherGuard.validate(generated, rowLimit);
        }
        return execute(tenantId, spaceId, sql, rowLimit);
    }

    private CypherResponse execute(String tenantId, String spaceId, String cypher, int limit) {
        CypherRunner runner = selectRunner();
        Map<String, Object> params = Map.of("tenantId", tenantId, "spaceId", spaceId, "limit", limit);
        long begin = System.currentTimeMillis();
        List<Map<String, Object>> rows;
        try {
            rows = runner.run(tenantId, spaceId, cypher, params);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Cypher 执行失败 engine={}", runner.engine(), e);
            throw ApiException.validation("Cypher 执行失败：" + e.getMessage());
        }
        long cost = System.currentTimeMillis() - begin;

        List<String> warnings = new ArrayList<>();
        if ("relational".equals(runner.engine())) {
            warnings.add("当前为关系型引擎，仅执行受限 Cypher 子集；如需完整 Cypher 请设置 oneai.graph.engine=neo4j");
        }
        return new CypherResponse(runner.engine(), cypher, rows, rows.size(), cost, warnings);
    }

    private CypherRunner selectRunner() {
        for (CypherRunner runner : runners) {
            if (runner.engine().equalsIgnoreCase(configuredEngine)) {
                return runner;
            }
        }
        for (CypherRunner runner : runners) {
            if ("relational".equals(runner.engine())) {
                return runner;
            }
        }
        if (runners.isEmpty()) {
            throw ApiException.validation("没有可用的 Cypher 执行器");
        }
        return runners.get(0);
    }

    // ---------- 提示词 ----------

    private String generate(String question, String schema, int limit) {
        String prompt = """
                你是图数据库查询翻译器。根据下面的本体 schema，把用户问题翻译成一条「只读」Cypher 语句。
                
                硬性规则：
                1. 只能输出 Cypher，不要输出任何解释、不要用 Markdown 代码围栏；
                2. 必须以 MATCH 开头，以 RETURN 结尾，只能包含 MATCH / WHERE / RETURN / LIMIT；
                3. 禁止 CREATE、MERGE、SET、DELETE、DETACH、REMOVE、CALL 等任何写操作；
                4. 节点必须使用 :OntologyInstance 标签，属性访问写成 变量.属性名；
                5. 每个节点都必须带 变量.tenantId = $tenantId 且 变量.spaceId = $spaceId 条件；
                6. 只能使用 schema 里出现过的属性名，不要臆造；
                7. 最多返回 %d 行，未确定时用 LIMIT %d；
                8. 关系两跳以内，写法形如 (a:OntologyInstance)-[:REL*1..2]->(b:OntologyInstance)；
                9. 禁止使用 OR、WITH、UNWIND，所有过滤条件必须用 AND 连接（否则会被安全校验拒绝）；
                10. 无法同时满足多个候选条件时，选择最能代表问题意图的那一个。
                
                可用属性：id、title、businessKey、typeId，以及各对象类型的 properties 中列出的属性名。
                
                示例：
                问题：哪些实例的标题包含"泵"
                MATCH (n:OntologyInstance) WHERE n.tenantId = $tenantId AND n.spaceId = $spaceId AND n.title CONTAINS '泵' RETURN n.title AS 名称, n.businessKey AS 编号 LIMIT 20
                
                问题：和"主轴承"直接相连的实例有哪些
                MATCH (a:OntologyInstance)-[:REL*1..1]->(b:OntologyInstance) WHERE a.tenantId = $tenantId AND a.spaceId = $spaceId AND b.tenantId = $tenantId AND b.spaceId = $spaceId AND a.title CONTAINS '主轴承' RETURN a.title AS 起点, b.title AS 终点 LIMIT 20
                
                本体 schema：
                %s
                
                用户问题：%s
                Cypher：
                """.formatted(limit, limit, schema, question);

        StringBuilder answer = new StringBuilder();
        try {
            chatModel.stream(List.of(
                    ModelMessage.system("你是严谨的图查询翻译器，只输出一条只读 Cypher，不输出任何多余文字。"),
                    ModelMessage.user(prompt)), answer::append);
        } catch (Exception e) {
            throw ApiException.validation("模型生成 Cypher 失败：" + e.getMessage());
        }

        String cypher = extractCypher(answer.toString());
        if (cypher.isBlank()) {
            throw ApiException.validation("模型没有生成有效的 Cypher，请换个问法");
        }
        return cypher;
    }

    /** 模型偶尔会带前言，从第一处 MATCH 开始截取。 */
    private String extractCypher(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        int index = text.toUpperCase(Locale.ROOT).indexOf("MATCH");
        if (index > 0) {
            text = text.substring(index);
        }
        int fence = text.indexOf("```");
        if (fence >= 0) {
            text = text.substring(0, fence);
        }
        return text.trim();
    }

    private String buildSchema(String tenantId, String spaceId) {
        List<OntologyTypeEntity> types = typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId);
        StringBuilder builder = new StringBuilder();
        int used = 0;
        for (OntologyTypeEntity type : types) {
            if (used >= MAX_TYPES_IN_PROMPT) {
                builder.append("...（其余类型省略）\n");
                break;
            }
            TypeDefinition definition = readDefinition(type.getDefinitionJson());
            if (OntologyTypeService.KIND_OBJECT.equals(type.getKind())) {
                builder.append("- 对象类型 ").append(type.getApiName())
                        .append("（").append(type.getDisplayName()).append("）");
                List<PropertyDef> properties = definition.propertiesOrEmpty();
                if (!properties.isEmpty()) {
                    List<String> names = new ArrayList<>();
                    for (PropertyDef property : properties) {
                        names.add(property.apiName());
                        if (names.size() >= 12) {
                            break;
                        }
                    }
                    builder.append(" properties: ").append(String.join(", ", names));
                }
                builder.append("，实例数 ").append(type.getInstanceCount());
                builder.append('\n');
                used++;
            } else if (OntologyTypeService.KIND_RELATION.equals(type.getKind())
                    && definition.relationSpec() != null) {
                builder.append("- 关系类型 ").append(type.getApiName())
                        .append("（").append(type.getDisplayName()).append("）")
                        .append("：").append(nullSafe(definition.relationSpec().sourceTypeApiName()))
                        .append(" -> ").append(nullSafe(definition.relationSpec().targetTypeApiName()))
                        .append('\n');
                used++;
            }
            if (used >= MAX_TYPES_IN_PROMPT) {
                break;
            }
        }
        if (builder.length() == 0) {
            builder.append("（本体里还没有可用的对象类型或关系类型）\n");
        }
        List<String> samples = sampleTitles(tenantId, spaceId);
        if (!samples.isEmpty()) {
            builder.append("实例样例：").append(String.join("、", samples)).append('\n');
        }
        return builder.toString();
    }

    private List<String> sampleTitles(String tenantId, String spaceId) {
        List<String> titles = new ArrayList<>();
        instanceRepository.findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId)
                .stream().limit(MAX_INSTANCE_SAMPLES)
                .forEach(instance -> titles.add(instance.getTitle()));
        return titles;
    }

    private TypeDefinition readDefinition(String json) {
        if (json == null || json.isBlank()) {
            return TypeDefinition.empty();
        }
        try {
            return objectMapper.readValue(json, TypeDefinition.class);
        } catch (Exception e) {
            return TypeDefinition.empty();
        }
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }

    /** 供诊断接口返回 schema 摘要。 */
    public Map<String, Object> describeSchema(String tenantId, String spaceId) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("engine", configuredEngine);
        info.put("schema", buildSchema(tenantId, spaceId));
        return info;
    }
}
