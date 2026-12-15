package com.oneai.contract.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * 对话相关契约。
 */
public final class ChatDtos {

    public record CreateSessionRequest(@Size(max = 128) String title) {
    }

    public record SessionView(String id, String title, Instant createdAt, Instant updatedAt) {
    }

    public record ChatRequest(
            @NotBlank String sessionId,
            List<String> knowledgeBaseIds,
            @NotBlank @Size(max = 8000) String message) {
    }

    public record MessageView(String id, String role, String content, Instant createdAt) {
    }

    public record Citation(String chunkId, String documentId, String documentName,
                            String snippet, double score, Integer pageNo) {
    }

    /** 对话日志：一次问答的完整记录，用于排障、评估与反馈闭环。 */
    public record ChatLogView(
            String id,
            String appId,
            String source,
            String userId,
            String question,
            String answer,
            int promptTokens,
            int completionTokens,
            int feedback,
            String feedbackNote,
            Instant createdAt) {
    }

    public record ChatLogStats(long total, long up, long down) {
    }

    public record FeedbackRequest(Integer value, @Size(max = 500) String note) {
    }

    private ChatDtos() {
    }
}
