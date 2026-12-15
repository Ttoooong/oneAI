package com.oneai.studio;

import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.StudioDtos.ChatFeedbackRequest;
import com.oneai.contract.studio.StudioDtos.ChatLogView;
import com.oneai.dal.entity.ChatLogEntity;
import com.oneai.dal.repo.ChatLogRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 应用对话日志：记录问答、收集点赞/点踩，供控制台对话页回看。
 */
@Service
public class ChatLogService {

    private final ChatLogRepository chatLogRepository;

    public ChatLogService(ChatLogRepository chatLogRepository) {
        this.chatLogRepository = chatLogRepository;
    }

    @Transactional
    public ChatLogEntity record(String tenantId, String appId, String userId, String question, String answer) {
        ChatLogEntity entity = new ChatLogEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setAppId(appId);
        entity.setUserId(userId);
        entity.setQuestion(question);
        entity.setAnswer(answer);
        entity.setCreatedAt(Instant.now());
        chatLogRepository.save(entity);
        return entity;
    }

    @Transactional(readOnly = true)
    public List<ChatLogView> list(String tenantId, String appId) {
        return chatLogRepository.findTop50ByTenantIdAndAppIdOrderByCreatedAtDesc(tenantId, appId).stream()
                .map(ChatLogService::toView)
                .toList();
    }

    @Transactional
    public ChatLogView feedback(String tenantId, String logId, ChatFeedbackRequest request) {
        String feedback = request.feedback().strip().toUpperCase();
        if (!"GOOD".equals(feedback) && !"BAD".equals(feedback) && !"NONE".equals(feedback)) {
            throw ApiException.validation("反馈只能是 GOOD / BAD / NONE");
        }
        ChatLogEntity entity = chatLogRepository.findByIdAndTenantId(logId, tenantId);
        if (entity == null) {
            throw ApiException.notFound("对话记录不存在");
        }
        entity.setFeedback("NONE".equals(feedback) ? null : feedback);
        entity.setFeedbackComment(request.comment());
        chatLogRepository.save(entity);
        return toView(entity);
    }

    private static ChatLogView toView(ChatLogEntity entity) {
        return new ChatLogView(entity.getId(), entity.getAppId(), entity.getQuestion(), entity.getAnswer(),
                entity.getFeedback(), entity.getFeedbackComment(), entity.getCreatedAt());
    }
}
