package com.oneai.api.web;

import com.oneai.account.AuditService;
import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.model.ModelDtos.CatalogView;
import com.oneai.contract.model.ModelDtos.CreateDefinitionRequest;
import com.oneai.contract.model.ModelDtos.CreateProviderRequest;
import com.oneai.contract.model.ModelDtos.CreateRouteRequest;
import com.oneai.contract.model.ModelDtos.DefinitionView;
import com.oneai.contract.model.ModelDtos.ProviderView;
import com.oneai.contract.model.ModelDtos.RouteView;
import com.oneai.contract.model.ModelDtos.UpdateProviderRequest;
import com.oneai.modelgateway.ModelCatalogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模型目录管理：供应商、模型定义、路由别名。
 */
@RestController
@RequestMapping("/api/v1/models")
public class ModelCatalogController {

    private final ModelCatalogService catalogService;
    private final AuditService auditService;

    public ModelCatalogController(ModelCatalogService catalogService, AuditService auditService) {
        this.catalogService = catalogService;
        this.auditService = auditService;
    }

    @GetMapping("/catalog")
    public ApiResult<CatalogView> catalog(HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request), catalogService.catalog(AuthContext.tenantId()));
    }

    @GetMapping("/providers")
    public ApiResult<List<ProviderView>> providers(HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request),
                catalogService.listProviders(AuthContext.tenantId()));
    }

    @PostMapping("/providers")
    public ApiResult<ProviderView> createProvider(@Valid @RequestBody CreateProviderRequest body,
                                                  HttpServletRequest request) {
        AuthContext.requireAdmin();
        ProviderView view = catalogService.createProvider(AuthContext.tenantId(), body);
        audit("model.provider.create", "model_provider", view.id(), request,
                Map.of("name", view.name(), "protocol", view.protocol()));
        return ApiResult.ok(RequestIds.of(request), view);
    }

    @PutMapping("/providers/{providerId}")
    public ApiResult<ProviderView> updateProvider(@PathVariable String providerId,
                                                  @RequestBody UpdateProviderRequest body,
                                                  HttpServletRequest request) {
        AuthContext.requireAdmin();
        ProviderView view = catalogService.updateProvider(AuthContext.tenantId(), providerId, body);
        audit("model.provider.update", "model_provider", providerId, request,
                Map.of("name", view.name(), "enabled", view.enabled()));
        return ApiResult.ok(RequestIds.of(request), view);
    }

    @DeleteMapping("/providers/{providerId}")
    public ApiResult<Void> deleteProvider(@PathVariable String providerId,
                                          HttpServletRequest request) {
        AuthContext.requireAdmin();
        catalogService.deleteProvider(AuthContext.tenantId(), providerId);
        audit("model.provider.delete", "model_provider", providerId, request, Map.of());
        return ApiResult.ok(RequestIds.of(request), null);
    }

    @GetMapping("/definitions")
    public ApiResult<List<DefinitionView>> definitions(HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request),
                catalogService.listDefinitions(AuthContext.tenantId()));
    }

    @PostMapping("/definitions")
    public ApiResult<DefinitionView> createDefinition(
            @Valid @RequestBody CreateDefinitionRequest body, HttpServletRequest request) {
        AuthContext.requireAdmin();
        DefinitionView view = catalogService.createDefinition(AuthContext.tenantId(), body);
        audit("model.definition.create", "model_definition", view.id(), request,
                Map.of("modelKey", view.modelKey(), "capability", view.capability()));
        return ApiResult.ok(RequestIds.of(request), view);
    }

    @DeleteMapping("/definitions/{definitionId}")
    public ApiResult<Void> deleteDefinition(@PathVariable String definitionId,
                                            HttpServletRequest request) {
        AuthContext.requireAdmin();
        catalogService.deleteDefinition(AuthContext.tenantId(), definitionId);
        audit("model.definition.delete", "model_definition", definitionId, request, Map.of());
        return ApiResult.ok(RequestIds.of(request), null);
    }

    @GetMapping("/routes")
    public ApiResult<List<RouteView>> routes(HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request), catalogService.listRoutes(AuthContext.tenantId()));
    }

    @PostMapping("/routes")
    public ApiResult<RouteView> createRoute(@Valid @RequestBody CreateRouteRequest body,
                                            HttpServletRequest request) {
        AuthContext.requireAdmin();
        RouteView view = catalogService.createRoute(AuthContext.tenantId(), body);
        audit("model.route.create", "model_route", view.id(), request,
                Map.of("alias", view.alias(), "strategy", view.strategy()));
        return ApiResult.ok(RequestIds.of(request), view);
    }

    @PutMapping("/routes/{routeId}")
    public ApiResult<RouteView> updateRoute(@PathVariable String routeId,
                                            @RequestBody CreateRouteRequest body,
                                            HttpServletRequest request) {
        AuthContext.requireAdmin();
        RouteView view = catalogService.updateRoute(AuthContext.tenantId(), routeId, body);
        audit("model.route.update", "model_route", routeId, request,
                Map.of("alias", view.alias(), "enabled", view.enabled()));
        return ApiResult.ok(RequestIds.of(request), view);
    }

    @DeleteMapping("/routes/{routeId}")
    public ApiResult<Void> deleteRoute(@PathVariable String routeId, HttpServletRequest request) {
        AuthContext.requireAdmin();
        catalogService.deleteRoute(AuthContext.tenantId(), routeId);
        audit("model.route.delete", "model_route", routeId, request, Map.of());
        return ApiResult.ok(RequestIds.of(request), null);
    }

    private void audit(String action, String resource, String resourceId,
                       HttpServletRequest request, Map<String, Object> detail) {
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), action, resource,
                resourceId, RequestIds.of(request), detail);
    }
}
