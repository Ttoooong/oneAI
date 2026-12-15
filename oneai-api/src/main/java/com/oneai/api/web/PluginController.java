package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.studio.PluginDtos.CreatePluginRequest;
import com.oneai.contract.studio.PluginDtos.ImportOpenApiRequest;
import com.oneai.contract.studio.PluginDtos.ImportOpenApiResult;
import com.oneai.contract.studio.PluginDtos.InvokePluginRequest;
import com.oneai.contract.studio.PluginDtos.InvokePluginResult;
import com.oneai.contract.studio.PluginDtos.PluginView;
import com.oneai.contract.studio.PluginDtos.UpdatePluginRequest;
import com.oneai.studio.PluginService;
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
 * 插件中心：HTTP 插件管理与 OpenAPI 导入。
 */
@RestController
@RequestMapping("/api/v1/studio/plugins")
public class PluginController {

    private final PluginService pluginService;

    public PluginController(PluginService pluginService) {
        this.pluginService = pluginService;
    }

    @GetMapping
    public ApiResult<List<PluginView>> list(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), pluginService.list(AuthContext.tenantId()));
    }

    @PostMapping
    public ApiResult<PluginView> create(@Valid @RequestBody CreatePluginRequest request,
                                        HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                pluginService.create(AuthContext.tenantId(), request));
    }

    @PutMapping("/{pluginId}")
    public ApiResult<PluginView> update(@PathVariable String pluginId,
                                        @Valid @RequestBody UpdatePluginRequest request,
                                        HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                pluginService.update(AuthContext.tenantId(), pluginId, request));
    }

    @DeleteMapping("/{pluginId}")
    public ApiResult<Void> delete(@PathVariable String pluginId, HttpServletRequest servletRequest) {
        pluginService.delete(AuthContext.tenantId(), pluginId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/{pluginId}/invoke")
    public ApiResult<InvokePluginResult> invoke(@PathVariable String pluginId,
                                                @RequestBody(required = false) InvokePluginRequest request,
                                                HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), pluginService.invoke(
                AuthContext.tenantId(), pluginId, request == null ? null : request.arguments()));
    }

    @PostMapping("/import")
    public ApiResult<ImportOpenApiResult> importOpenApi(@Valid @RequestBody ImportOpenApiRequest request,
                                                        HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                pluginService.importOpenApi(AuthContext.tenantId(), request.spec()));
    }
}
