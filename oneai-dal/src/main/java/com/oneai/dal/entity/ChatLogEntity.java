package com.oneai.dal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 对话日志。每条记录对应一次「用户提问 -> 模型回答」，支持点赞/点踩反馈。
 *
 * <p>{@code appId} 为空表示未绑定应用的通用对话；{@code source} 标记入口
 * （CONSOLE 控制台 / SHARE 分享页 / KB 通用对话），便于区分不同渠道的质量。
 */
@Entity
@Table(name = "oneai_chat_log",
        indexes = {
                @Index(name = "idx_chat_log_tenant", columnList = "tenant_id,created_at"),
                @Index(name = "idx_chat_log_app", columnList = "tenant_id,app_id")
        })
@Getter
@Setter
@NoArgsConstructor
public class ChatLogEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "app_id", length = 36)
    private String appId;

    @Column(name = "session_id", length = 36)
    private String sessionId;

    @Column(name = "share_id", length = 36)
    private String shareId;

    @Column(nullable = false, length = 16)
    private String source;

    @Column(name = "user_id", length = 64)
    private String userId;

    @Lob
    @Column(nullable = false)
    private String question;

    @Lob
    @Column(nullable = false)
    private String answer;

    @Column(name = "prompt_tokens", nullable = false)
    private int promptTokens;

    @Column(name = "completion_tokens", nullable = false)
    private int completionTokens;

    /** 0 未反馈 / 1 点赞 / -1 点踩。 */
    @Column(nullable = false)
    private int feedback;

    @Column(name = "feedback_note", length = 512)
    private String feedbackNote;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "feedback_at")
    private Instant feedbackAt;
}
