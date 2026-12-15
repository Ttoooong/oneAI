package com.oneai.api.web;

import com.oneai.account.ApiKeyService;
import com.oneai.account.AuditService;
import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.apikey.ApiKeyDtos.ApiKeyView;
import com.oneai.contract.apikey.ApiKeyDtos.CreateApiKeyRequest;
import com.oneai.contract.apikey.ApiKeyDtos.CreatedApiKeyView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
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
    private final AuditService auditService;

    public ApiKeyController(ApiKeyService apiKeyService, AuditService auditService) {
        this.apiKeyService = apiKeyService;
        this.auditService = auditService;
    }

    @PostMapping
    public ApiResult<CreatedApiKeyView> create(@Valid @RequestBody CreateApiKeyRequest request,
                                               HttpServletRequest servletRequest) {
        String requestId = RequestIds.of(servletRequest);
        CreatedApiKeyView created = apiKeyService.create(AuthContext.tenantId(), request.name());
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), "apikey.create",
                "api_key", created.id(), requestId, Map.of("name", created.name()));
        return ApiResult.ok(requestId, created);
    }

    @GetMapping
    public ApiResult<List<ApiKeyView>> list(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), apiKeyService.list(AuthContext.tenantId()));
    }
}
