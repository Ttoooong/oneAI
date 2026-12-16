package com.oneai.api.web;

import com.oneai.common.api.ApiResult;
import com.oneai.contract.studio.StudioDtos.WorkflowRunView;
import com.oneai.studio.TriggerService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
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

    /**
     * Webhook 触发。GET 用于连通性探测与浏览器验证，此时使用触发器配置的默认输入；
     * POST 携带的业务请求体会覆盖默认输入。
     */
    @RequestMapping(value = "/hooks/{token}", method = {RequestMethod.GET, RequestMethod.POST})
    public ApiResult<WorkflowRunView> hook(@PathVariable String token,
                                           @RequestBody(required = false) String body,
                                           @RequestParam(required = false) String input,
                                           HttpServletRequest servletRequest) {
        String payload = body == null || body.isBlank() ? input : body;
        return ApiResult.ok(RequestIds.of(servletRequest), triggerService.handleWebhook(token, payload));
    }
}
