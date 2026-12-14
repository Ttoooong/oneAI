package com.oneai.dal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 知识库成员。{@code role}: OWNER / ADMIN / MEMBER / VIEWER。
 */
@Entity
@Table(name = "oneai_kb_member",
        indexes = @Index(name = "idx_kb_member_kb", columnList = "tenant_id,kb_id"))
@Getter
@Setter
@NoArgsConstructor
public class KbMemberEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "kb_id", nullable = false, length = 36)
    private String kbId;

    @Column(name = "user_id", nullable = false, length = 36)
    private String userId;

    @Column(nullable = false, length = 16)
    private String role;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
