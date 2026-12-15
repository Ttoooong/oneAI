package com.oneai.api.web;

import com.oneai.common.api.ApiResult;
import com.oneai.contract.studio.StudioDtos.WorkflowRunView;
import com.oneai.studio.WorkflowTriggerService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开 Webhook：凭触发器 token 调用工作流，不需要登录态。
 */
@RestController
@RequestMapping("/api/v1/public/hooks")
public class PublicHookController {

    private final WorkflowTriggerService triggerService;

    public PublicHookController(WorkflowTriggerService triggerService) {
        this.triggerService = triggerService;
    }

    @PostMapping("/{token}")
    public ApiResult<WorkflowRunView> run(@PathVariable String token,
                                          @RequestBody(required = false) Map<String, Object> body,
                                          HttpServletRequest servletRequest) {
        String input = body == null || body.get("input") == null ? null : String.valueOf(body.get("input"));
        return ApiResult.ok(RequestIds.of(servletRequest), triggerService.runByToken(token, input));
    }
}
