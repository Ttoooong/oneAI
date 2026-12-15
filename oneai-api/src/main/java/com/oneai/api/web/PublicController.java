package com.oneai.api.web;

import com.oneai.common.api.ApiResult;
import com.oneai.contract.studio.StudioDtos.WorkflowRunView;
import com.oneai.studio.TriggerService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开入口：工作流 Webhook。鉴权只依赖不可猜测的 token，不经过登录过滤器。
 */
@RestController
@RequestMapping("/api/v1/public")
public class PublicController {

    private final TriggerService triggerService;

    public PublicController(TriggerService triggerService) {
        this.triggerService = triggerService;
    }

    @PostMapping("/hooks/{token}")
    public ApiResult<WorkflowRunView> hook(@PathVariable String token,
                                           @RequestBody(required = false) String body,
                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), triggerService.handleWebhook(token, body));
    }
}
