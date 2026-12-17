package com.oneai.graph;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.ActionExecuteRequest;
import com.oneai.contract.graph.GraphDtos.ActionExecuteResponse;
import com.oneai.contract.graph.GraphDtos.ActionSpec;
import com.oneai.contract.graph.GraphDtos.FunctionInvokeRequest;
import com.oneai.contract.graph.GraphDtos.FunctionInvokeResponse;
import com.oneai.contract.graph.GraphDtos.FunctionSpec;
import com.oneai.contract.graph.GraphDtos.InstanceDto;
import com.oneai.contract.graph.GraphDtos.PropertyEffect;
import com.oneai.contract.graph.GraphDtos.UpdateInstanceRequest;
import com.oneai.dal.entity.OntologyInstanceEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import com.oneai.graph.model.TypeDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 动作与函数运行时：把本体里的 ACTION / FUNCTION 真正执行起来。
 *
 * <p>动作 = 前置条件校验 + 一组属性赋值表达式，执行后写回实例并留历史；
 * 函数 = 无副作用的表达式求值，可被动作或外部接口复用。</p>
 *
 * <p>刻意不执行任意脚本：两者都只走 {@link RuleExpression} 的受限语法，
 * 因此执行动作不会变成远程代码执行入口。</p>
 */
@Service
public class OntologyActionService {

    private static final Logger log = LoggerFactory.getLogger(OntologyActionService.class);

    private final OntologyTypeRepository typeRepository;
    private final OntologyInstanceRepository instanceRepository;
    private final OntologyInstanceService instanceService;
    private final ObjectMapper objectMapper;

    public OntologyActionService(OntologyTypeRepository typeRepository,
                                 OntologyInstanceRepository instanceRepository,
                                 OntologyInstanceService instanceService,
                                 ObjectMapper objectMapper) {
        this.typeRepository = typeRepository;
        this.instanceRepository = instanceRepository;
        this.instanceService = instanceService;
        this.objectMapper = objectMapper;
    }

    /**
     * 执行动作：校验前置条件 → 计算属性变更 → 写回实例。
     */
    public ActionExecuteResponse execute(String tenantId, String spaceId, String actionTypeId,
                                         ActionExecuteRequest request, String operatorId) {
        OntologyTypeEntity action = requireType(tenantId, actionTypeId, OntologyTypeService.KIND_ACTION);
        OntologyInstanceEntity instance = instanceRepository
                .findByIdAndTenantId(request.instanceId(), tenantId)
                .orElseThrow(() -> ApiException.notFound("对象实例不存在"));
        String actualSpaceId = instance.getSpaceId() == null ? spaceId : instance.getSpaceId();

        TypeDefinition definition = readDefinition(action.getDefinitionJson());
        ActionSpec spec = definition.actionSpec();
        if (spec == null) {
            throw ApiException.validation("动作类型没有配置规格");
        }
        if (Boolean.TRUE.equals(spec.requiresApproval()) && !Boolean.TRUE.equals(request.approved())) {
            throw ApiException.validation("该动作为需审批动作，请审批后带上 approved=true 再执行");
        }

        Map<String, Object> values = new LinkedHashMap<>(readProperties(instance.getPropertiesJson()));
        values.put("title", instance.getTitle());
        values.put("businessKey", instance.getBusinessKey());
        values.put("id", instance.getId());
        if (request.parameters() != null) {
            values.putAll(request.parameters());
        }

        List<String> path = new ArrayList<>();
        path.add("载入动作「" + action.getDisplayName() + "」与实例「" + instance.getTitle() + "」");

        String precondition = spec.validationExpression();
        if (precondition != null && !precondition.isBlank()) {
            boolean allowed;
            try {
                allowed = RuleExpression.evaluate(precondition, values);
            } catch (Exception e) {
                throw ApiException.validation("动作前置条件无法求值：" + e.getMessage());
            }
            if (!allowed) {
                throw ApiException.validation("动作前置条件不满足：" + precondition);
            }
            path.add("前置条件成立：" + precondition);
        }

        List<PropertyEffect> effects = spec.effects();
        if (effects == null || effects.isEmpty()) {
            throw ApiException.validation("动作没有配置执行效果（effects），请先定义属性变更表达式");
        }

        Map<String, Object> updated = new LinkedHashMap<>(readProperties(instance.getPropertiesJson()));
        List<String> changes = new ArrayList<>();
        for (PropertyEffect effect : effects) {
            if (effect == null || effect.property() == null || effect.property().isBlank()) {
                continue;
            }
            Object value;
            try {
                value = normalize(RuleExpression.evaluateValue(effect.expression(), values,
                        RuleExpression.LinkResolver.empty()));
            } catch (Exception e) {
                throw ApiException.validation("动作效果表达式无法求值：" + effect.expression());
            }
            updated.put(effect.property(), value);
            changes.add(effect.property() + " = " + value);
            path.add("设置 " + effect.property() + " ← " + effect.expression());
        }
        if (changes.isEmpty()) {
            throw ApiException.validation("动作没有产生任何属性变更");
        }

        InstanceDto dto = instanceService.updateInstance(tenantId, actualSpaceId, instance.getId(),
                new UpdateInstanceRequest(instance.getTitle(), updated), operatorId);
        log.info("动作执行完成 tenant={} action={} instance={} changes={}", tenantId,
                action.getApiName(), instance.getId(), changes.size());
        return new ActionExecuteResponse(action.getId(), action.getDisplayName(), changes, dto, path);
    }

    /**
     * 调用函数：对入参求值表达式，返回结果。函数不允许有副作用。
     */
    public FunctionInvokeResponse invoke(String tenantId, String spaceId, String functionTypeId,
                                         FunctionInvokeRequest request) {
        OntologyTypeEntity function = requireType(tenantId, functionTypeId, OntologyTypeService.KIND_FUNCTION);
        TypeDefinition definition = readDefinition(function.getDefinitionJson());
        FunctionSpec spec = definition.functionSpec();
        if (spec == null || spec.body() == null || spec.body().isBlank()) {
            throw ApiException.validation("函数没有配置表达式（body）");
        }
        Map<String, Object> values = new LinkedHashMap<>();
        if (request != null && request.parameters() != null) {
            values.putAll(request.parameters());
        }
        Object raw;
        try {
            raw = RuleExpression.evaluateValue(spec.body(), values, RuleExpression.LinkResolver.empty());
        } catch (Exception e) {
            throw ApiException.validation("函数表达式求值失败：" + e.getMessage());
        }
        return new FunctionInvokeResponse(function.getId(), function.getDisplayName(),
                spec.returnType(), cast(raw, spec.returnType()));
    }

    /**
     * 浮点运算会出现 55.00000000000001 这类噪声，写回前做一次收敛：
     * 整数结果转 long，其余保留 6 位小数。
     */
    private Object normalize(Object value) {
        if (value instanceof Double number) {
            if (number == Math.rint(number) && Math.abs(number) < 1e15) {
                return number.longValue();
            }
            return Math.round(number * 1_000_000d) / 1_000_000d;
        }
        return value;
    }

    private Object cast(Object raw, String returnType) {
        if (raw == null || returnType == null || returnType.isBlank()) {
            return raw;
        }
        return switch (returnType.trim().toUpperCase()) {
            case "TEXT", "STRING" -> String.valueOf(raw);
            case "NUMBER" -> raw instanceof Number number ? number.doubleValue() : null;
            case "BOOLEAN" -> {
                if (raw instanceof Boolean bool) {
                    yield bool;
                }
                if (raw instanceof Number number) {
                    yield number.doubleValue() != 0;
                }
                yield "true".equalsIgnoreCase(String.valueOf(raw).trim());
            }
            default -> raw;
        };
    }

    private OntologyTypeEntity requireType(String tenantId, String typeId, String kind) {
        OntologyTypeEntity type = typeRepository.findByIdAndTenantId(typeId, tenantId)
                .orElseThrow(() -> ApiException.notFound("本体类型不存在"));
        if (!kind.equals(type.getKind())) {
            throw ApiException.validation("类型种类不匹配，期望 " + kind);
        }
        return type;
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
