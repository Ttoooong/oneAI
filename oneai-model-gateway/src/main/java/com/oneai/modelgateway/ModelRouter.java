package com.oneai.modelgateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.dal.entity.ModelDefinitionEntity;
import com.oneai.dal.entity.ModelProviderEntity;
import com.oneai.dal.entity.ModelRouteEntity;
import com.oneai.dal.repo.ModelDefinitionRepository;
import com.oneai.dal.repo.ModelProviderRepository;
import com.oneai.dal.repo.ModelRouteRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 别名 → 候选模型列表。解析顺序：路由优先级 / 权重降序，过滤停用的模型与供应商。
 *
 * <p>未命中路由时返回空列表，网关回退到部署配置的默认模型（兼容旧行为）。
 */
@Component
public class ModelRouter {

    private static final Logger log = LoggerFactory.getLogger(ModelRouter.class);

    public static final String STRATEGY_PRIORITY = "PRIORITY";
    public static final String STRATEGY_WEIGHTED = "WEIGHTED";
    static final List<String> STRATEGIES = List.of(STRATEGY_PRIORITY, STRATEGY_WEIGHTED);

    private final ModelRouteRepository routeRepository;
    private final ModelDefinitionRepository definitionRepository;
    private final ModelProviderRepository providerRepository;
    private final ObjectMapper objectMapper;

    public ModelRouter(ModelRouteRepository routeRepository,
                       ModelDefinitionRepository definitionRepository,
                       ModelProviderRepository providerRepository,
                       ObjectMapper objectMapper) {
        this.routeRepository = routeRepository;
        this.definitionRepository = definitionRepository;
        this.providerRepository = providerRepository;
        this.objectMapper = objectMapper;
    }

    public List<RouteCandidate> resolve(String tenantId, String alias) {
        if (tenantId == null || alias == null || alias.isBlank()) {
            return List.of();
        }
        return routeRepository.findFirstByTenantIdAndAliasAndEnabledTrue(tenantId, alias)
                .map(route -> candidates(tenantId, route))
                .orElse(List.of());
    }

    private List<RouteCandidate> candidates(String tenantId, ModelRouteEntity route) {
        List<Target> targets = parseTargets(route.getTargets());
        List<Target> ordered = order(route.getStrategy(), targets);
        List<RouteCandidate> candidates = new ArrayList<>(ordered.size());
        for (Target target : ordered) {
            ModelDefinitionEntity definition =
                    definitionRepository.findByIdAndTenantId(target.modelId(), tenantId)
                            .filter(ModelDefinitionEntity::isEnabled)
                            .orElse(null);
            if (definition == null) {
                log.debug("路由目标模型不可用 alias={} modelId={}", route.getAlias(), target.modelId());
                continue;
            }
            ModelProviderEntity provider =
                    providerRepository.findByIdAndTenantId(definition.getProviderId(), tenantId)
                            .filter(ModelProviderEntity::isEnabled)
                            .orElse(null);
            if (provider == null) {
                log.debug("路由目标供应商不可用 alias={} model={}", route.getAlias(),
                        definition.getModelKey());
                continue;
            }
            candidates.add(new RouteCandidate(route.getAlias(), definition, provider));
        }
        return candidates;
    }

    private List<Target> parseTargets(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            List<Target> targets = new ArrayList<>();
            for (JsonNode node : root) {
                String modelId = node.path("modelId").asText(null);
                if (modelId == null || modelId.isBlank()) {
                    continue;
                }
                targets.add(new Target(modelId,
                        node.path("priority").asInt(1),
                        Math.max(1, node.path("weight").asInt(100))));
            }
            return targets;
        } catch (Exception ex) {
            log.warn("路由目标 JSON 解析失败，按空处理: {}", ex.getMessage());
            return List.of();
        }
    }

    /** PRIORITY：priority 升序；WEIGHTED：权重降序（权重高者优先承接流量，其余按序降级）。 */
    static List<Target> order(String strategy, List<Target> targets) {
        Comparator<Target> comparator = STRATEGY_WEIGHTED.equalsIgnoreCase(strategy)
                ? Comparator.comparingInt(Target::weight).reversed()
                        .thenComparingInt(Target::priority)
                : Comparator.comparingInt(Target::priority)
                        .thenComparing(Comparator.comparingInt(Target::weight).reversed());
        return targets.stream().sorted(comparator).toList();
    }

    record Target(String modelId, int priority, int weight) {
    }
}
