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
            /** 参与检索的本体空间，命中实体后会沿关系扩展补充结构化事实。 */
            List<String> ontologySpaceIds,
            @NotBlank @Size(max = 8000) String message) {
    }

    public record MessageView(String id, String role, String content, Instant createdAt) {
    }

    public record Citation(String chunkId, String documentId, String documentName,
                            String snippet, double score, Integer pageNo) {
    }

    private ChatDtos() {
    }
}
