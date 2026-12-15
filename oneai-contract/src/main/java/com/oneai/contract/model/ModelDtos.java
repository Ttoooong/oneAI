package com.oneai.contract.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 模型目录与路由契约。
 *
 * <p>凭据只向上游透传，接口响应永远只返回 {@code hasCredential}，不回显明文或密文。
 */
public final class ModelDtos {

    /** 供应商视图：不含任何凭据信息。 */
    public record ProviderView(String id, String name, String protocol, String baseUrl,
                               boolean hasCredential, boolean enabled, Instant createdAt) {
    }

    public record CreateProviderRequest(
            @NotBlank @Size(max = 64) String name,
            @NotBlank @Size(max = 32) String protocol,
            @Size(max = 512) String baseUrl,
            String apiKey,
            Boolean enabled) {
    }

    /** 未提供的字段保持不变；{@code apiKey} 为空字符串表示不修改。 */
    public record UpdateProviderRequest(
            @Size(max = 64) String name,
            @Size(max = 32) String protocol,
            @Size(max = 512) String baseUrl,
            String apiKey,
            Boolean enabled) {
    }

    public record DefinitionView(String id, String providerId, String providerName, String modelKey,
                                 String displayName, String capability, int contextWindow,
                                 BigDecimal inputPricePerMillion, BigDecimal outputPricePerMillion,
                                 boolean enabled, Instant createdAt) {
    }

    public record CreateDefinitionRequest(
            @NotBlank String providerId,
            @NotBlank @Size(max = 128) String modelKey,
            @Size(max = 128) String displayName,
            String capability,
            Integer contextWindow,
            BigDecimal inputPricePerMillion,
            BigDecimal outputPricePerMillion,
            Boolean enabled) {
    }

    public record RouteTargetView(String modelId, int priority, int weight) {
    }

    public record RouteView(String id, String alias, String strategy,
                            List<RouteTargetView> targets, boolean enabled, Instant createdAt) {
    }

    public record CreateRouteRequest(
            @NotBlank @Size(max = 64) String alias,
            String strategy,
            List<RouteTargetView> targets,
            Boolean enabled) {
    }

    /** 控制台一次性拉取的目录快照。 */
    public record CatalogView(List<ProviderView> providers, List<DefinitionView> definitions,
                              List<RouteView> routes) {
    }

    private ModelDtos() {
    }
}
