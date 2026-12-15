package com.oneai.api.web;

import com.oneai.account.ApiKeyService;
import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.apikey.ApiKeyDtos.ApiKeyView;
import com.oneai.contract.apikey.ApiKeyDtos.CreateApiKeyRequest;
import com.oneai.contract.apikey.ApiKeyDtos.CreatedApiKeyView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放 API Key 管理。
 */
@RestController
@RequestMapping("/api/v1/api-keys")
public class ApiKeyController {

    private final ApiKeyService apiKeyService;

    public ApiKeyController(ApiKeyService apiKeyService) {
        this.apiKeyService = apiKeyService;
    }

    @PostMapping
    public ApiResult<CreatedApiKeyView> create(@Valid @RequestBody CreateApiKeyRequest request,
                                               HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest), apiKeyService.create(AuthContext.tenantId(),
                request.name(), request.scopes(), request.expiresAt()));
    }

    @GetMapping
    public ApiResult<List<ApiKeyView>> list(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), apiKeyService.list(AuthContext.tenantId()));
    }

    @PostMapping("/{keyId}/revoke")
    public ApiResult<Void> revoke(@PathVariable String keyId, HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        apiKeyService.revoke(AuthContext.tenantId(), keyId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/{keyId}/rotate")
    public ApiResult<CreatedApiKeyView> rotate(@PathVariable String keyId, HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                apiKeyService.rotate(AuthContext.tenantId(), keyId));
    }
}
