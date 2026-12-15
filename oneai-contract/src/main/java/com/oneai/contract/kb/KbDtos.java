package com.oneai.contract.kb;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * 知识库契约：知识库、文档、分块、检索、成员。
 */
public final class KbDtos {

    private KbDtos() {
    }

    /** 知识库配置。字段全部可空，未填写时取服务端默认值。 */
    public record KbSettings(
            String chunkMode,
            Integer chunkSize,
            String delimiter,
            Integer overlap,
            String trainingMode,
            String searchMode,
            Integer topK,
            Double similarity,
            Boolean rerank,
            Boolean queryExtension) {
    }

    public record CreateKbRequest(
            @NotBlank @Size(max = 64) String name,
            @Size(max = 500) String description,
            String type,
            String parentId,
            KbSettings settings,
            List<String> tags) {
    }

    public record UpdateKbRequest(
            @Size(max = 64) String name,
            @Size(max = 500) String description,
            KbSettings settings,
            List<String> tags) {
    }

    public record KbView(
            String id,
            String name,
            String description,
            String type,
            String parentId,
            long documentCount,
            long chunkCount,
            KbSettings settings,
            List<String> tags,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record IngestTextRequest(
            @NotBlank @Size(max = 128) String name,
            @NotBlank String content,
            String folderId,
            List<String> tags) {
    }

    public record IngestFileRequest(
            @NotBlank @Size(max = 36) String fileId,
            String folderId,
            List<String> tags) {
    }

    public record IngestLinkRequest(
            @NotBlank @Size(max = 1024) String url,
            String folderId,
            List<String> tags) {
    }

    public record DocumentView(
            String id,
            String name,
            String status,
            long chunkCount,
            String sourceType,
            String fileId,
            String type,
            String folderId,
            List<String> tags,
            String errorMessage,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record ChunkView(
            String id,
            String documentId,
            int seq,
            String content,
            String question,
            int tokenCount,
            boolean enabled,
            Instant createdAt) {
    }

    public record CreateChunkRequest(@NotBlank String content, String question) {
    }

    public record UpdateChunkRequest(String content, String question, Boolean enabled) {
    }

    public record SearchRequest(
            @NotBlank @Size(max = 2000) String query,
            Integer topK,
            String mode,
            Double similarity,
            Boolean rerank,
            Boolean queryExtension,
            List<String> tags) {
    }

    public record SearchHit(
            String chunkId,
            String documentId,
            String documentName,
            String content,
            String question,
            double score,
            String source) {
    }

    public record SearchResponse(List<SearchHit> hits, String mode, long durationMs) {
    }

    public record MemberView(
            String id,
            String userId,
            String email,
            String displayName,
            String role,
            Instant createdAt) {
    }

    public record AddMemberRequest(@NotBlank String email, String role) {
    }

    /** 异步训练任务：QUEUED / RUNNING / SUCCESS / FAILED。 */
    public record TrainingJobView(
            String id,
            String kbId,
            String documentId,
            String status,
            int progress,
            String message,
            int attempts,
            Instant createdAt,
            Instant startedAt,
            Instant finishedAt) {
    }
}
