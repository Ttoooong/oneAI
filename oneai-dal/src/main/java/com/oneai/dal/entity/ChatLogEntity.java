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
 * 应用对话日志。控制台对话页、分享页与 OpenAI 兼容端点都会写入，
 * 用于历史查看、点赞/点踩反馈与数据集回流。
 */
@Entity
@Table(name = "oneai_chat_log",
        indexes = @Index(name = "idx_chat_log_app", columnList = "tenant_id,app_id,created_at"))
@Getter
@Setter
@NoArgsConstructor
public class ChatLogEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "app_id", nullable = false, length = 36)
    private String appId;

    @Column(name = "user_id", length = 36)
    private String userId;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String question;

    @Lob
    @Column(columnDefinition = "MEDIUMTEXT")
    private String answer;

    /** GOOD / BAD / null。 */
    @Column(length = 16)
    private String feedback;

    @Column(name = "feedback_comment", length = 500)
    private String feedbackComment;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
