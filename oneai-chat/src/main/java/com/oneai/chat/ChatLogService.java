package com.oneai.chat;

import com.oneai.common.error.ApiException;
import com.oneai.contract.chat.ChatDtos.ChatLogStats;
import com.oneai.contract.chat.ChatDtos.ChatLogView;
import com.oneai.dal.entity.ChatLogEntity;
import com.oneai.dal.repo.ChatLogRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 对话日志与反馈。日志只追加，反馈在最近一次操作后覆盖。
 */
@Service
public class ChatLogService {

    private static final int MAX_LIMIT = 200;

    private final ChatLogRepository logRepository;

    public ChatLogService(ChatLogRepository logRepository) {
        this.logRepository = logRepository;
    }

    @Transactional
    public String record(String tenantId, String appId, String sessionId, String shareId, String source,
                         String userId, String question, String answer,
                         int promptTokens, int completionTokens) {
        ChatLogEntity entity = new ChatLogEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setAppId(appId);
        entity.setSessionId(sessionId);
        entity.setShareId(shareId);
        entity.setSource(source == null || source.isBlank() ? "CONSOLE" : source.toUpperCase());
        entity.setUserId(userId);
        entity.setQuestion(question == null ? "" : question);
        entity.setAnswer(answer == null ? "" : answer);
        entity.setPromptTokens(promptTokens);
        entity.setCompletionTokens(completionTokens);
        entity.setFeedback(0);
        entity.setCreatedAt(Instant.now());
        logRepository.save(entity);
        return entity.getId();
    }

    @Transactional
    public ChatLogView feedback(String tenantId, String logId, Integer value, String note) {
        ChatLogEntity entity = logRepository.findById(logId)
                .filter(log -> log.getTenantId().equals(tenantId))
                .orElseThrow(() -> ApiException.notFound("对话记录不存在"));
        return applyFeedback(entity, value, note);
    }

    /** 分享页反馈：只允许对本次分享产生的日志操作，避免跨应用篡改。 */
    @Transactional
    public ChatLogView feedbackByShare(String tenantId, String shareId, String logId, Integer value, String note) {
        ChatLogEntity entity = logRepository.findById(logId)
                .filter(log -> log.getTenantId().equals(tenantId) && shareId.equals(log.getShareId()))
                .orElseThrow(() -> ApiException.notFound("对话记录不存在"));
        return applyFeedback(entity, value, note);
    }

    private ChatLogView applyFeedback(ChatLogEntity entity, Integer value, String note) {
        int normalized = value == null ? 0 : value;
        if (normalized != 0 && normalized != 1 && normalized != -1) {
            throw ApiException.validation("反馈值只能是 1、-1 或 0");
        }
        entity.setFeedback(normalized);
        entity.setFeedbackNote(normalized == 0 ? null : note);
        entity.setFeedbackAt(Instant.now());
        logRepository.save(entity);
        return toView(entity);
    }

    @Transactional(readOnly = true)
    public List<ChatLogView> list(String tenantId, String appId, Integer feedback, int limit) {
        int size = Math.max(1, Math.min(MAX_LIMIT, limit));
        return logRepository.search(tenantId, blankToNull(appId), feedback, PageRequest.of(0, size)).stream()
                .map(ChatLogService::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public ChatLogStats stats(String tenantId, String appId) {
        String normalizedAppId = blankToNull(appId);
        long total = normalizedAppId == null
                ? logRepository.countByTenantId(tenantId)
                : logRepository.countByTenantIdAndAppId(tenantId, normalizedAppId);
        long up = normalizedAppId == null
                ? logRepository.countByTenantIdAndFeedback(tenantId, 1)
                : logRepository.countByTenantIdAndAppIdAndFeedback(tenantId, normalizedAppId, 1);
        long down = normalizedAppId == null
                ? logRepository.countByTenantIdAndFeedback(tenantId, -1)
                : logRepository.countByTenantIdAndAppIdAndFeedback(tenantId, normalizedAppId, -1);
        return new ChatLogStats(total, up, down);
    }

    private static ChatLogView toView(ChatLogEntity entity) {
        return new ChatLogView(entity.getId(), entity.getAppId(), entity.getSource(), entity.getUserId(),
                entity.getQuestion(), entity.getAnswer(), entity.getPromptTokens(),
                entity.getCompletionTokens(), entity.getFeedback(), entity.getFeedbackNote(),
                entity.getCreatedAt());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
