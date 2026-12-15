package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.account.MetricsService;
import com.oneai.account.QuotaService;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.tenant.TenantDtos.MetricsOverviewView;
import com.oneai.contract.tenant.TenantDtos.QuotaView;
import com.oneai.contract.tenant.TenantDtos.UpdateQuotaRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 套餐配额与指标面板接口。
 */
@RestController
public class QuotaController {

    private final QuotaService quotaService;
    private final MetricsService metricsService;

    public QuotaController(QuotaService quotaService, MetricsService metricsService) {
        this.quotaService = quotaService;
        this.metricsService = metricsService;
    }

    @GetMapping("/api/v1/tenant/quota")
    public ApiResult<QuotaView> quota(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), quotaService.view(AuthContext.tenantId()));
    }

    @PutMapping("/api/v1/tenant/quota")
    public ApiResult<QuotaView> updateQuota(@Valid @RequestBody UpdateQuotaRequest request,
                                           HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                quotaService.update(AuthContext.tenantId(), request));
    }

    @GetMapping("/api/v1/metrics/overview")
    public ApiResult<MetricsOverviewView> overview(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                metricsService.overview(AuthContext.tenantId()));
    }
}
