package com.oneai.modelgateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.oneai.common.error.ApiException;
import com.oneai.contract.model.ModelDtos.CatalogView;
import com.oneai.contract.model.ModelDtos.CreateDefinitionRequest;
import com.oneai.contract.model.ModelDtos.CreateProviderRequest;
import com.oneai.contract.model.ModelDtos.CreateRouteRequest;
import com.oneai.contract.model.ModelDtos.DefinitionView;
import com.oneai.contract.model.ModelDtos.ProviderView;
import com.oneai.contract.model.ModelDtos.RouteTargetView;
import com.oneai.contract.model.ModelDtos.RouteView;
import com.oneai.contract.model.ModelDtos.UpdateProviderRequest;
import com.oneai.dal.entity.ModelDefinitionEntity;
import com.oneai.dal.entity.ModelProviderEntity;
import com.oneai.dal.entity.ModelRouteEntity;
import com.oneai.dal.repo.ModelDefinitionRepository;
import com.oneai.dal.repo.ModelProviderRepository;
import com.oneai.dal.repo.ModelRouteRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 模型目录管理：供应商、模型定义、路由。
 *
 * <p>所有查询与写入都按租户隔离，跨租户访问统一 404；删除前校验引用，避免悬空配置。
 */
@Service
public class ModelCatalogService {

    private static final Set<String> PROTOCOLS =
            new LinkedHashSet<>(List.of("openai", "minimax", "spring-ai", "fake"));
    private static final Set<String> CAPABILITIES = new LinkedHashSet<>(List.of("CHAT", "EMBEDDING"));

    private final ModelProviderRepository providerRepository;
    private final ModelDefinitionRepository definitionRepository;
    private final ModelRouteRepository routeRepository;
    private final ProviderCredentialCipher cipher;
    private final ObjectMapper objectMapper;

    public ModelCatalogService(ModelProviderRepository providerRepository,
                               ModelDefinitionRepository definitionRepository,
                               ModelRouteRepository routeRepository,
                               ProviderCredentialCipher cipher,
                               ObjectMapper objectMapper) {
        this.providerRepository = providerRepository;
        this.definitionRepository = definitionRepository;
        this.routeRepository = routeRepository;
        this.cipher = cipher;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public CatalogView catalog(String tenantId) {
        List<ModelProviderEntity> providers =
                providerRepository.findByTenantIdOrderByCreatedAtAsc(tenantId);
        Map<String, String> providerNames = providers.stream()
                .collect(Collectors.toMap(ModelProviderEntity::getId, ModelProviderEntity::getName));
        return new CatalogView(
                providers.stream().map(this::toView).toList(),
                definitionRepository.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                        .map(definition -> toView(definition,
                                providerNames.getOrDefault(definition.getProviderId(), "已删除")))
                        .toList(),
                routeRepository.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                        .map(this::toView).toList());
    }

    @Transactional(readOnly = true)
    public List<ProviderView> listProviders(String tenantId) {
        return providerRepository.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                .map(this::toView).toList();
    }

    @Transactional
    public ProviderView createProvider(String tenantId, CreateProviderRequest request) {
        String protocol = normalizeProtocol(request.protocol());
        String name = requireText(request.name(), "供应商名称不能为空");
        if (providerRepository.existsByTenantIdAndName(tenantId, name)) {
            throw ApiException.conflict("供应商名称已存在");
        }
        validateEndpoint(protocol, request.baseUrl());

        ModelProviderEntity entity = new ModelProviderEntity();
        Instant now = Instant.now();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setName(name);
        entity.setProtocol(protocol);
        entity.setBaseUrl(trimToNull(request.baseUrl()));
        entity.setCredentialCipher(cipher.encrypt(request.apiKey()));
        entity.setEnabled(request.enabled() == null || request.enabled());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return toView(providerRepository.save(entity));
    }

    @Transactional
    public ProviderView updateProvider(String tenantId, String providerId,
                                       UpdateProviderRequest request) {
        ModelProviderEntity entity = providerRepository.findByIdAndTenantId(providerId, tenantId)
                .orElseThrow(() -> ApiException.notFound("供应商不存在"));
        if (request.name() != null && !request.name().isBlank()
                && !request.name().trim().equals(entity.getName())) {
            if (providerRepository.existsByTenantIdAndName(tenantId, request.name().trim())) {
                throw ApiException.conflict("供应商名称已存在");
            }
            entity.setName(request.name().trim());
        }
        if (request.protocol() != null && !request.protocol().isBlank()) {
            entity.setProtocol(normalizeProtocol(request.protocol()));
        }
        if (request.baseUrl() != null) {
            entity.setBaseUrl(trimToNull(request.baseUrl()));
        }
        if (request.apiKey() != null && !request.apiKey().isBlank()) {
            entity.setCredentialCipher(cipher.encrypt(request.apiKey()));
        }
        if (request.enabled() != null) {
            entity.setEnabled(request.enabled());
        }
        validateEndpoint(entity.getProtocol(), entity.getBaseUrl());
        entity.setUpdatedAt(Instant.now());
        return toView(providerRepository.save(entity));
    }

    @Transactional
    public void deleteProvider(String tenantId, String providerId) {
        ModelProviderEntity entity = providerRepository.findByIdAndTenantId(providerId, tenantId)
                .orElseThrow(() -> ApiException.notFound("供应商不存在"));
        if (!definitionRepository.findByTenantIdAndProviderId(tenantId, providerId).isEmpty()) {
            throw ApiException.conflict("请先删除该供应商下的模型定义");
        }
        providerRepository.delete(entity);
    }

    @Transactional(readOnly = true)
    public List<DefinitionView> listDefinitions(String tenantId) {
        Map<String, String> providerNames = providerRepository
                .findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                .collect(Collectors.toMap(ModelProviderEntity::getId, ModelProviderEntity::getName));
        return definitionRepository.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                .map(definition -> toView(definition,
                        providerNames.getOrDefault(definition.getProviderId(), "已删除")))
                .toList();
    }

    @Transactional
    public DefinitionView createDefinition(String tenantId, CreateDefinitionRequest request) {
        ModelProviderEntity provider =
                providerRepository.findByIdAndTenantId(request.providerId(), tenantId)
                        .orElseThrow(() -> ApiException.notFound("供应商不存在"));
        String capability = normalizeCapability(request.capability());

        ModelDefinitionEntity entity = new ModelDefinitionEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setProviderId(provider.getId());
        entity.setModelKey(requireText(request.modelKey(), "模型标识不能为空"));
        entity.setDisplayName(request.displayName() == null || request.displayName().isBlank()
                ? request.modelKey().trim() : request.displayName().trim());
        entity.setCapability(capability);
        entity.setContextWindow(request.contextWindow() == null
                ? 8192 : Math.max(1, request.contextWindow()));
        entity.setInputPricePerMillion(request.inputPricePerMillion());
        entity.setOutputPricePerMillion(request.outputPricePerMillion());
        entity.setEnabled(request.enabled() == null || request.enabled());
        entity.setCreatedAt(Instant.now());
        return toView(definitionRepository.save(entity), provider.getName());
    }

    @Transactional
    public void deleteDefinition(String tenantId, String definitionId) {
        ModelDefinitionEntity entity =
                definitionRepository.findByIdAndTenantId(definitionId, tenantId)
                        .orElseThrow(() -> ApiException.notFound("模型定义不存在"));
        if (routeRepository.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                .anyMatch(route -> targetModelIds(route.getTargets()).contains(definitionId))) {
            throw ApiException.conflict("该模型仍被路由引用，请先调整路由");
        }
        definitionRepository.delete(entity);
    }

    @Transactional(readOnly = true)
    public List<RouteView> listRoutes(String tenantId) {
        return routeRepository.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                .map(this::toView).toList();
    }

    @Transactional
    public RouteView createRoute(String tenantId, CreateRouteRequest request) {
        String alias = requireText(request.alias(), "路由别名不能为空");
        if (routeRepository.existsByTenantIdAndAlias(tenantId, alias)) {
            throw ApiException.conflict("路由别名已存在");
        }
        ModelRouteEntity entity = new ModelRouteEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setAlias(alias);
        entity.setStrategy(normalizeStrategy(request.strategy()));
        entity.setTargets(writeTargets(tenantId, request.targets()));
        entity.setEnabled(request.enabled() == null || request.enabled());
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(Instant.now());
        return toView(routeRepository.save(entity));
    }

    @Transactional
    public RouteView updateRoute(String tenantId, String routeId, CreateRouteRequest request) {
        ModelRouteEntity entity = routeRepository.findByIdAndTenantId(routeId, tenantId)
                .orElseThrow(() -> ApiException.notFound("路由不存在"));
        if (request.alias() != null && !request.alias().isBlank()) {
            String alias = request.alias().trim();
            if (!alias.equals(entity.getAlias())) {
                if (routeRepository.existsByTenantIdAndAlias(tenantId, alias)) {
                    throw ApiException.conflict("路由别名已存在");
                }
                entity.setAlias(alias);
            }
        }
        if (request.strategy() != null && !request.strategy().isBlank()) {
            entity.setStrategy(normalizeStrategy(request.strategy()));
        }
        if (request.targets() != null) {
            entity.setTargets(writeTargets(tenantId, request.targets()));
        }
        if (request.enabled() != null) {
            entity.setEnabled(request.enabled());
        }
        entity.setUpdatedAt(Instant.now());
        return toView(routeRepository.save(entity));
    }

    @Transactional
    public void deleteRoute(String tenantId, String routeId) {
        ModelRouteEntity entity = routeRepository.findByIdAndTenantId(routeId, tenantId)
                .orElseThrow(() -> ApiException.notFound("路由不存在"));
        routeRepository.delete(entity);
    }

    private String writeTargets(String tenantId, List<RouteTargetView> targets) {
        if (targets == null || targets.isEmpty()) {
            throw ApiException.validation("路由至少需要一个模型目标");
        }
        ArrayNode array = objectMapper.createArrayNode();
        for (RouteTargetView target : targets) {
            if (target == null || target.modelId() == null || target.modelId().isBlank()) {
                throw ApiException.validation("路由目标缺少 modelId");
            }
            ModelDefinitionEntity definition =
                    definitionRepository.findByIdAndTenantId(target.modelId(), tenantId)
                            .orElseThrow(() -> ApiException.validation(
                                    "路由目标模型不存在：" + target.modelId()));
            ObjectNode node = array.addObject();
            node.put("modelId", definition.getId());
            node.put("priority", target.priority() <= 0 ? 1 : target.priority());
            node.put("weight", target.weight() <= 0 ? 100 : target.weight());
        }
        return array.toString();
    }

    private Set<String> targetModelIds(String json) {
        Set<String> ids = new LinkedHashSet<>();
        if (json == null || json.isBlank()) {
            return ids;
        }
        try {
            for (JsonNode node : objectMapper.readTree(json)) {
                String id = node.path("modelId").asText(null);
                if (id != null) {
                    ids.add(id);
                }
            }
        } catch (Exception ignored) {
            // 非法 JSON 不影响删除判断，路由解析时也会按空处理
        }
        return ids;
    }

    private List<RouteTargetView> readTargets(String json) {
        List<RouteTargetView> targets = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            for (JsonNode node : objectMapper.readTree(json)) {
                targets.add(new RouteTargetView(node.path("modelId").asText(null),
                        node.path("priority").asInt(1), node.path("weight").asInt(100)));
            }
        } catch (Exception ignored) {
            return List.of();
        }
        return targets;
    }

    private ProviderView toView(ModelProviderEntity entity) {
        return new ProviderView(entity.getId(), entity.getName(), entity.getProtocol(),
                entity.getBaseUrl(), entity.getCredentialCipher() != null, entity.isEnabled(),
                entity.getCreatedAt());
    }

    private DefinitionView toView(ModelDefinitionEntity entity, String providerName) {
        return new DefinitionView(entity.getId(), entity.getProviderId(), providerName,
                entity.getModelKey(), entity.getDisplayName(), entity.getCapability(),
                entity.getContextWindow(), entity.getInputPricePerMillion(),
                entity.getOutputPricePerMillion(), entity.isEnabled(), entity.getCreatedAt());
    }

    private RouteView toView(ModelRouteEntity entity) {
        return new RouteView(entity.getId(), entity.getAlias(), entity.getStrategy(),
                readTargets(entity.getTargets()), entity.isEnabled(), entity.getCreatedAt());
    }

    private static String normalizeProtocol(String protocol) {
        String value = protocol == null ? "" : protocol.trim().toLowerCase();
        if (!PROTOCOLS.contains(value)) {
            throw ApiException.validation("不支持的协议：" + protocol);
        }
        return value;
    }

    private static String normalizeCapability(String capability) {
        String value = capability == null || capability.isBlank()
                ? "CHAT" : capability.trim().toUpperCase();
        if (!CAPABILITIES.contains(value)) {
            throw ApiException.validation("不支持的能力类型：" + capability);
        }
        return value;
    }

    private static String normalizeStrategy(String strategy) {
        String value = strategy == null || strategy.isBlank()
                ? ModelRouter.STRATEGY_PRIORITY : strategy.trim().toUpperCase();
        if (!ModelRouter.STRATEGIES.contains(value)) {
            throw ApiException.validation("不支持的路由策略：" + strategy);
        }
        return value;
    }

    private static void validateEndpoint(String protocol, String baseUrl) {
        if (!"fake".equals(protocol) && (baseUrl == null || baseUrl.isBlank())) {
            throw ApiException.validation("协议 " + protocol + " 必须配置 baseUrl");
        }
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw ApiException.validation(message);
        }
        return value.trim();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
