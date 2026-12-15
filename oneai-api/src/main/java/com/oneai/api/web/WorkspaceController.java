package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.account.AuthService;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.auth.AuthDtos.AuthView;
import com.oneai.contract.auth.AuthDtos.WorkspaceView;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 多工作空间：列出当前账号加入的工作空间并切换。
 */
@RestController
@RequestMapping("/api/v1/tenant/workspaces")
public class WorkspaceController {

    private final AuthService authService;

    public WorkspaceController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping
    public ApiResult<List<WorkspaceView>> workspaces(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), authService.workspaces(AuthContext.userId()));
    }

    @PostMapping("/{tenantId}/switch")
    public ApiResult<AuthView> switchWorkspace(@PathVariable String tenantId,
                                               HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                authService.switchWorkspace(AuthContext.userId(), tenantId));
    }
}
