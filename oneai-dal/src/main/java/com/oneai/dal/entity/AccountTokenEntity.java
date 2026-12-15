package com.oneai.dal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 一次性账号令牌：邮箱验证与密码找回。使用后标记 usedAt，过期即失效。
 */
@Entity
@Table(name = "oneai_account_token",
        uniqueConstraints = @UniqueConstraint(name = "uk_account_token", columnNames = "token"),
        indexes = @Index(name = "idx_account_token_user", columnList = "user_id,type"))
@Getter
@Setter
@NoArgsConstructor
public class AccountTokenEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "user_id", nullable = false, length = 36)
    private String userId;

    /** EMAIL_VERIFY / PASSWORD_RESET。 */
    @Column(nullable = false, length = 16)
    private String type;

    @Column(nullable = false, length = 64)
    private String token;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
