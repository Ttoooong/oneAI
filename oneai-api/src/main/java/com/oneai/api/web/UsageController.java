package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.usage.UsageDtos.UsageResponse;
import com.oneai.account.UsageService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用量统计。
 */
@RestController
@RequestMapping("/api/v1/usage")
public class UsageController {

    private final UsageService usageService;

    public UsageController(UsageService usageService) {
        this.usageService = usageService;
    }

    @GetMapping
    public ApiResult<UsageResponse> usage(@RequestParam(required = false) Integer windowDays,
                                          HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                usageService.summary(AuthContext.tenantId(), windowDays));
    }
}
