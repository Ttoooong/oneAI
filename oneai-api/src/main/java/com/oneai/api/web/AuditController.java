package com.oneai.api.web;

import com.oneai.account.AuditService;
import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.audit.AuditDtos.AuditLogResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审计日志查询，按租户隔离。
 */
@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    public ApiResult<AuditLogResponse> list(@RequestParam(required = false) Integer limit,
                                            HttpServletRequest request) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(request),
                auditService.list(AuthContext.tenantId(), limit));
    }
}
