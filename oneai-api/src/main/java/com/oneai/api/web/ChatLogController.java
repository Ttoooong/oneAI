package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.chat.ChatLogService;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.chat.ChatDtos.ChatLogStats;
import com.oneai.contract.chat.ChatDtos.ChatLogView;
import com.oneai.contract.chat.ChatDtos.FeedbackRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 对话日志与反馈 API。
 */
@RestController
@RequestMapping("/api/v1/chat/logs")
public class ChatLogController {

    private final ChatLogService chatLogService;

    public ChatLogController(ChatLogService chatLogService) {
        this.chatLogService = chatLogService;
    }

    @GetMapping
    public ApiResult<List<ChatLogView>> list(@RequestParam(required = false) String appId,
                                             @RequestParam(required = false) Integer feedback,
                                             @RequestParam(defaultValue = "100") int limit,
                                             HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                chatLogService.list(AuthContext.tenantId(), appId, feedback, limit));
    }

    @GetMapping("/stats")
    public ApiResult<ChatLogStats> stats(@RequestParam(required = false) String appId,
                                         HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                chatLogService.stats(AuthContext.tenantId(), appId));
    }

    @PostMapping("/{logId}/feedback")
    public ApiResult<ChatLogView> feedback(@PathVariable String logId,
                                           @Valid @RequestBody FeedbackRequest request,
                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), chatLogService.feedback(
                AuthContext.tenantId(), logId, request.value(), request.note()));
    }
}
