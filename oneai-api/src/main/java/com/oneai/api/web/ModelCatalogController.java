package com.oneai.api.web;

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
import com.oneai.gateway.ModelCatalogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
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

    public ModelCatalogController(ModelCatalogService catalogService) {
        this.catalogService = catalogService;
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
        return ApiResult.ok(RequestIds.of(request),
                catalogService.createProvider(AuthContext.tenantId(), body));
    }

    @PutMapping("/providers/{providerId}")
    public ApiResult<ProviderView> updateProvider(@PathVariable String providerId,
                                                  @RequestBody UpdateProviderRequest body,
                                                  HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request),
                catalogService.updateProvider(AuthContext.tenantId(), providerId, body));
    }

    @DeleteMapping("/providers/{providerId}")
    public ApiResult<Void> deleteProvider(@PathVariable String providerId,
                                          HttpServletRequest request) {
        catalogService.deleteProvider(AuthContext.tenantId(), providerId);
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
        return ApiResult.ok(RequestIds.of(request),
                catalogService.createDefinition(AuthContext.tenantId(), body));
    }

    @DeleteMapping("/definitions/{definitionId}")
    public ApiResult<Void> deleteDefinition(@PathVariable String definitionId,
                                            HttpServletRequest request) {
        catalogService.deleteDefinition(AuthContext.tenantId(), definitionId);
        return ApiResult.ok(RequestIds.of(request), null);
    }

    @GetMapping("/routes")
    public ApiResult<List<RouteView>> routes(HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request), catalogService.listRoutes(AuthContext.tenantId()));
    }

    @PostMapping("/routes")
    public ApiResult<RouteView> createRoute(@Valid @RequestBody CreateRouteRequest body,
                                            HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request),
                catalogService.createRoute(AuthContext.tenantId(), body));
    }

    @PutMapping("/routes/{routeId}")
    public ApiResult<RouteView> updateRoute(@PathVariable String routeId,
                                            @RequestBody CreateRouteRequest body,
                                            HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request),
                catalogService.updateRoute(AuthContext.tenantId(), routeId, body));
    }

    @DeleteMapping("/routes/{routeId}")
    public ApiResult<Void> deleteRoute(@PathVariable String routeId, HttpServletRequest request) {
        catalogService.deleteRoute(AuthContext.tenantId(), routeId);
        return ApiResult.ok(RequestIds.of(request), null);
    }
}
