package com.oneai.graph;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.RuleEvaluationResponse;
import com.oneai.contract.graph.GraphDtos.RuleInference;
import com.oneai.contract.graph.GraphDtos.RuleSpec;
import com.oneai.contract.graph.GraphDtos.RuleViolation;
import com.oneai.dal.entity.OntologyEdgeEntity;
import com.oneai.dal.entity.OntologyInstanceEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyEdgeRepository;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import com.oneai.graph.model.TypeDefinition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 规则约束与推理引擎：让本体里的业务规则真正参与数据校验与结论推导。
 *
 * <p>此前 {@code ActionSpec.validationExpression} 只是一个存起来没人用的字段。
 * 这里把它和 RULE 类型的 {@link RuleSpec} 一起接进执行链：</p>
 *
 * <ul>
 *   <li>作为约束（constraint）：条件不成立时阻止写入，用于"价格不能为负"这类硬约束；</li>
 *   <li>作为推理（inference）：条件成立时产出结论，用于"压力大于 10MPa 判定为高压"这类业务判断。</li>
 * </ul>
 *
 * <p>条件表达式是受限语法，不做任意脚本执行：字段比较 + AND/OR + 括号外的一层组合。</p>
 */
@Service
public class OntologyRuleService {

    private static final Logger log = LoggerFactory.getLogger(OntologyRuleService.class);

    private final OntologyTypeRepository typeRepository;
    private final OntologyInstanceRepository instanceRepository;
    private final OntologyEdgeRepository edgeRepository;
    private final ObjectMapper objectMapper;

    public OntologyRuleService(OntologyTypeRepository typeRepository,
                               OntologyInstanceRepository instanceRepository,
                               OntologyEdgeRepository edgeRepository,
                               ObjectMapper objectMapper) {
        this.typeRepository = typeRepository;
        this.instanceRepository = instanceRepository;
        this.edgeRepository = edgeRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * 评估一个实例：返回命中的违规与推理结论。
     */
    public RuleEvaluationResponse evaluateInstance(String tenantId, String spaceId, String instanceId) {
        OntologyInstanceEntity instance = instanceRepository.findByIdAndTenantId(instanceId, tenantId)
                .orElseThrow(() -> ApiException.notFound("对象实例不存在"));
        OntologyTypeEntity instanceType = typeRepository.findByIdAndTenantId(instance.getTypeId(), tenantId)
                .orElse(null);
        Map<String, Object> values = new LinkedHashMap<>(readProperties(instance.getPropertiesJson()));
        values.put("title", instance.getTitle());
        values.put("businessKey", instance.getBusinessKey());
        values.put("id", instance.getId());

        List<OntologyTypeEntity> types = typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId);

        List<RuleViolation> violations = new ArrayList<>();
        List<RuleInference> inferences = new ArrayList<>();
        List<String> path = new ArrayList<>();
        path.add("载入实例「" + instance.getTitle() + "」及其属性 " + values.keySet());

        for (OntologyTypeEntity type : types) {
            if (!OntologyTypeService.KIND_RULE.equals(type.getKind())) {
                continue;
            }
            TypeDefinition definition = readDefinition(type.getDefinitionJson());
            RuleSpec rule = definition.ruleSpec();
            if (rule == null || Boolean.FALSE.equals(rule.enabled())) {
                continue;
            }
            String target = rule.appliesToTypeApiName();
            if (target != null && !target.isBlank()
                    && (instanceType == null || !target.equals(instanceType.getApiName()))) {
                continue;
            }
            String condition = rule.condition();
            if (condition == null || condition.isBlank()) {
                continue;
            }
            boolean matched;
            try {
                matched = RuleExpression.evaluate(condition, values,
                        linkResolver(tenantId, spaceId, instance.getId()));
            } catch (Exception e) {
                log.debug("规则表达式求值失败 rule={}", type.getApiName(), e);
                path.add("规则「" + type.getDisplayName() + "」表达式无法求值，已跳过");
                continue;
            }
            boolean asConstraint = Boolean.TRUE.equals(rule.asConstraint());
            if (asConstraint) {
                if (matched) {
                    path.add("规则「" + type.getDisplayName() + "」约束满足：" + condition);
                } else {
                    String severity = rule.severity() == null ? "ERROR" : rule.severity().toUpperCase();
                    violations.add(new RuleViolation(type.getId(), type.getDisplayName(), severity,
                            "不满足规则约束：" + condition,
                            rule.consequence() == null ? "" : rule.consequence()));
                    path.add("规则「" + type.getDisplayName() + "」不通过：" + condition);
                }
            } else if (matched) {
                inferences.add(new RuleInference(type.getId(), type.getDisplayName(),
                        rule.consequence() == null ? condition : rule.consequence(),
                        "条件成立：" + condition));
                path.add("规则「" + type.getDisplayName() + "」命中，推出：" +
                        (rule.consequence() == null ? condition : rule.consequence()));
            } else {
                path.add("规则「" + type.getDisplayName() + "」未命中：" + condition);
            }
        }

        boolean passed = violations.stream()
                .noneMatch(violation -> "ERROR".equalsIgnoreCase(violation.severity()));
        return new RuleEvaluationResponse(instance.getId(), instance.getTitle(), passed, violations, inferences,
                path);
    }

    /**
     * 写入前校验：只拦 ERROR 级约束，WARN 级放行。
     *
     * @throws ApiException 命中硬约束时抛出
     */
    public void enforceConstraints(String tenantId, String spaceId, String typeId,
                                   Map<String, Object> properties, String title) {
        OntologyTypeEntity instanceType = typeRepository.findByIdAndTenantId(typeId, tenantId).orElse(null);
        if (instanceType == null) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>(properties == null ? Map.of() : properties);
        values.put("title", title == null ? "" : title);

        for (OntologyTypeEntity type : typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId)) {
            if (!OntologyTypeService.KIND_RULE.equals(type.getKind())) {
                continue;
            }
            RuleSpec rule = readDefinition(type.getDefinitionJson()).ruleSpec();
            if (rule == null || Boolean.FALSE.equals(rule.enabled()) || !Boolean.TRUE.equals(rule.asConstraint())) {
                continue;
            }
            if (rule.appliesToTypeApiName() != null && !rule.appliesToTypeApiName().isBlank()
                    && !rule.appliesToTypeApiName().equals(instanceType.getApiName())) {
                continue;
            }
            if (rule.condition() == null || rule.condition().isBlank()) {
                continue;
            }
            boolean matched;
            try {
                matched = RuleExpression.evaluate(rule.condition(), values);
            } catch (Exception e) {
                continue;
            }
            if (!matched && "ERROR".equalsIgnoreCase(rule.severity() == null ? "ERROR" : rule.severity())) {
                throw ApiException.validation("违反业务规则「" + type.getDisplayName() + "」："
                        + (rule.consequence() == null || rule.consequence().isBlank()
                        ? rule.condition() : rule.consequence()));
            }
        }
    }

    /**
     * 动作前置条件校验：让 {@code ActionSpec.validationExpression} 真正生效。
     */
    public RuleEvaluationResponse evaluateAction(String tenantId, String actionTypeId,
                                                 Map<String, Object> properties) {
        OntologyTypeEntity actionType = typeRepository.findByIdAndTenantId(actionTypeId, tenantId)
                .orElseThrow(() -> ApiException.notFound("动作类型不存在"));
        TypeDefinition definition = readDefinition(actionType.getDefinitionJson());
        String expression = definition.actionSpec() == null ? null : definition.actionSpec().validationExpression();
        Map<String, Object> values = new LinkedHashMap<>(properties == null ? Map.of() : properties);

        List<RuleViolation> violations = new ArrayList<>();
        List<RuleInference> inferences = new ArrayList<>();
        List<String> path = new ArrayList<>();
        path.add("校验动作「" + actionType.getDisplayName() + "」的前置条件");
        if (expression == null || expression.isBlank()) {
            path.add("未配置前置条件，默认放行");
            return new RuleEvaluationResponse(actionTypeId, actionType.getDisplayName(), true,
                    violations, inferences, path);
        }
        boolean matched;
        try {
            matched = RuleExpression.evaluate(expression, values);
        } catch (Exception e) {
            throw ApiException.validation("动作前置条件无法求值：" + expression);
        }
        if (matched) {
            path.add("前置条件成立：" + expression);
            String effect = definition.actionSpec().effectDescription();
            if (effect != null && !effect.isBlank()) {
                inferences.add(new RuleInference(actionTypeId, actionType.getDisplayName(), effect,
                        "前置条件成立：" + expression));
            }
        } else {
            path.add("前置条件不成立：" + expression);
            violations.add(new RuleViolation(actionTypeId, actionType.getDisplayName(), "ERROR",
                    "前置条件不满足：" + expression,
                    definition.actionSpec().effectDescription() == null
                            ? "" : definition.actionSpec().effectDescription()));
        }
        return new RuleEvaluationResponse(actionTypeId, actionType.getDisplayName(), matched,
                violations, inferences, path);
    }

    /**
     * 一跳关系解析器：{@code LINK(Rel[, Type])} 返回关联实例的属性视图。
     *
     * <p>同一次求值内按 (关系, 目标类型) 缓存，避免同一关系被重复查询。</p>
     */
    private RuleExpression.LinkResolver linkResolver(String tenantId, String spaceId, String anchorId) {
        Map<String, List<Object>> cache = new HashMap<>();
        return (relationApiName, targetTypeApiName) -> cache.computeIfAbsent(
                relationApiName + "|" + (targetTypeApiName == null ? "" : targetTypeApiName),
                key -> loadLinked(tenantId, spaceId, anchorId, relationApiName, targetTypeApiName));
    }

    private List<Object> loadLinked(String tenantId, String spaceId, String anchorId,
                                    String relationApiName, String targetTypeApiName) {
        if (anchorId == null || relationApiName == null || relationApiName.isBlank()) {
            return List.of();
        }
        OntologyTypeEntity relation = typeRepository
                .findByTenantIdAndSpaceIdAndApiName(tenantId, spaceId, relationApiName).orElse(null);
        if (relation == null || !OntologyTypeService.KIND_RELATION.equals(relation.getKind())) {
            return List.of();
        }
        List<String> targetIds = edgeRepository.findByFromId(tenantId, spaceId, anchorId).stream()
                .filter(edge -> relation.getId().equals(edge.getRelationTypeId()))
                .map(OntologyEdgeEntity::getToId)
                .distinct()
                .toList();
        if (targetIds.isEmpty()) {
            return List.of();
        }
        Map<String, OntologyTypeEntity> types = new LinkedHashMap<>();
        for (OntologyTypeEntity type : typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId)) {
            types.put(type.getId(), type);
        }
        List<Object> result = new ArrayList<>();
        for (OntologyInstanceEntity target : instanceRepository.findAllById(targetIds)) {
            OntologyTypeEntity type = types.get(target.getTypeId());
            if (targetTypeApiName != null && !targetTypeApiName.isBlank()
                    && (type == null || !targetTypeApiName.equals(type.getApiName()))) {
                continue;
            }
            Map<String, Object> view = new LinkedHashMap<>(readProperties(target.getPropertiesJson()));
            view.put("id", target.getId());
            view.put("title", target.getTitle());
            view.put("businessKey", target.getBusinessKey());
            view.put("typeApiName", type == null ? "" : type.getApiName());
            result.add(view);
        }
        return result;
    }

    private Map<String, Object> readProperties(String json) {        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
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
}
