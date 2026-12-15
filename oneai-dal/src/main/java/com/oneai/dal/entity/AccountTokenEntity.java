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
 * 一次性账号令牌：邮箱验证、找回密码。令牌使用后写入 {@code usedAt}，不可重复使用。
 */
@Entity
@Table(name = "oneai_account_token",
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
    @Column(nullable = false, length = 24)
    private String type;

    @Column(nullable = false, unique = true, length = 64)
    private String token;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
