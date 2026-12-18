package com.oneai.modelgateway;

import com.oneai.dal.entity.ModelDefinitionEntity;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.ModelDefinitionRepository;
import com.oneai.dal.repo.UsageRecordRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * 网关用量落库：把一次调用写成可计费的用量记录。
 *
 * <p>模型来自路由时按模型定义价格计算成本；未配置价格或走默认模型时成本为 0，
 * 但 token 与请求仍然记录，避免计量断档。
 */
@Component
public class GatewayUsageRecorder {

    private final UsageRecordRepository usageRepository;
    private final ModelDefinitionRepository definitionRepository;
    private final PricingCalculator pricingCalculator;

    public GatewayUsageRecorder(UsageRecordRepository usageRepository,
                                ModelDefinitionRepository definitionRepository,
                                PricingCalculator pricingCalculator) {
        this.usageRepository = usageRepository;
        this.definitionRepository = definitionRepository;
        this.pricingCalculator = pricingCalculator;
    }

    public UsageRecordEntity recordChat(String tenantId, String userId, ChatExecution execution,
                                        String requestId) {
        BigDecimal cost = BigDecimal.ZERO;
        if (execution.modelDefinitionId() != null) {
            cost = definitionRepository.findById(execution.modelDefinitionId())
                    .map(definition -> pricingCalculator.cost(definition.getInputPricePerMillion(),
                            definition.getOutputPricePerMillion(), execution.promptTokens(),
                            execution.completionTokens()))
                    .orElse(BigDecimal.ZERO);
        }
        UsageRecordEntity record = base(tenantId, userId, "CHAT", execution.model(),
                execution.promptTokens(), execution.completionTokens(), execution.estimatedUsage(),
                requestId);
        record.setProviderId(execution.providerId());
        record.setModelDefinitionId(execution.modelDefinitionId());
        record.setRouteAlias(execution.routeAlias());
        record.setCost(cost);
        return usageRepository.save(record);
    }

    public UsageRecordEntity recordEmbedding(String tenantId, String userId, String model,
                                             int promptTokens, boolean estimated, String requestId) {
        ModelDefinitionEntity definition = definitionRepository
                .findFirstByTenantIdAndModelKeyAndCapability(tenantId, model, "EMBEDDING")
                .orElse(null);
        BigDecimal cost = definition == null ? BigDecimal.ZERO
                : pricingCalculator.cost(definition.getInputPricePerMillion(),
                        definition.getOutputPricePerMillion(), promptTokens, 0);
        UsageRecordEntity record = base(tenantId, userId, "EMBEDDING", model, promptTokens, 0,
                estimated, requestId);
        if (definition != null) {
            record.setProviderId(definition.getProviderId());
            record.setModelDefinitionId(definition.getId());
        }
        record.setCost(cost);
        return usageRepository.save(record);
    }

    private UsageRecordEntity base(String tenantId, String userId, String kind, String model,
                                   int promptTokens, int completionTokens, boolean estimated,
                                   String requestId) {
        UsageRecordEntity record = new UsageRecordEntity();
        record.setId(UUID.randomUUID().toString());
        record.setTenantId(tenantId);
        record.setUserId(userId);
        record.setKind(kind);
        record.setModel(model);
        record.setPromptTokens(promptTokens);
        record.setCompletionTokens(completionTokens);
        record.setEstimated(estimated);
        record.setRequestId(requestId);
        record.setCost(BigDecimal.ZERO);
        record.setCreatedAt(Instant.now());
        return record;
    }
}
