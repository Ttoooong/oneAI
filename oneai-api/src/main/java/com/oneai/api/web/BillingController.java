package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.account.BillingService;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.billing.BillingDtos.BillingSummary;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 账单汇总：按模型与按天查看 token 与成本。
 */
@RestController
@RequestMapping("/api/v1/billing")
public class BillingController {

    private final BillingService billingService;

    public BillingController(BillingService billingService) {
        this.billingService = billingService;
    }

    @GetMapping("/summary")
    public ApiResult<BillingSummary> summary(@RequestParam(required = false) Integer windowDays,
                                             HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request),
                billingService.summary(AuthContext.tenantId(), windowDays));
    }
}
