package com.oneai.api.web;

import com.oneai.account.AuditService;
import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.studio.StudioDtos.CreateQuotaPolicyRequest;
import com.oneai.contract.studio.StudioDtos.QuotaPolicyView;
import com.oneai.studio.ToolQuotaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工具级配额管理：按 TOOL / SKILL 维度限制每分钟调用次数。
 */
@RestController
@RequestMapping("/api/v1/studio/quotas")
public class QuotaController {

    private final ToolQuotaService quotaService;
    private final AuditService auditService;

    public QuotaController(ToolQuotaService quotaService, AuditService auditService) {
        this.quotaService = quotaService;
        this.auditService = auditService;
    }

    @GetMapping
    public ApiResult<List<QuotaPolicyView>> list(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), quotaService.list(AuthContext.tenantId()));
    }

    @PostMapping
    public ApiResult<QuotaPolicyView> create(@Valid @RequestBody CreateQuotaPolicyRequest request,
                                             HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        QuotaPolicyView view = quotaService.create(AuthContext.tenantId(), request);
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), "quota.create",
                "quota_policy", view.id(), RequestIds.of(servletRequest),
                Map.of("scope", view.scope(), "target", view.target(),
                        "limitPerMinute", view.limitPerMinute()));
        return ApiResult.ok(RequestIds.of(servletRequest), view);
    }

    @DeleteMapping("/{policyId}")
    public ApiResult<Void> delete(@PathVariable String policyId, HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        quotaService.delete(AuthContext.tenantId(), policyId);
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), "quota.delete",
                "quota_policy", policyId, RequestIds.of(servletRequest), Map.of());
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }
}
