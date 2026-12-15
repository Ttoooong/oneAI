package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.dal.entity.AccountTokenEntity;
import com.oneai.dal.repo.AccountTokenRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 一次性令牌：邮箱验证 30 分钟有效，密码重置 1 小时有效。
 */
@Service
public class AccountTokenService {

    public static final String EMAIL_VERIFY = "EMAIL_VERIFY";
    public static final String PASSWORD_RESET = "PASSWORD_RESET";

    private final AccountTokenRepository tokenRepository;

    public AccountTokenService(AccountTokenRepository tokenRepository) {
        this.tokenRepository = tokenRepository;
    }

    @Transactional
    public String issue(String userId, String type) {
        tokenRepository.deleteByUserIdAndType(userId, type);
        AccountTokenEntity entity = new AccountTokenEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setUserId(userId);
        entity.setType(type);
        entity.setToken(UUID.randomUUID().toString().replace("-", ""));
        entity.setExpiresAt(Instant.now().plus(
                PASSWORD_RESET.equals(type) ? Duration.ofHours(1) : Duration.ofMinutes(30)));
        entity.setCreatedAt(Instant.now());
        tokenRepository.save(entity);
        return entity.getToken();
    }

    @Transactional
    public AccountTokenEntity consume(String token, String expectedType) {
        AccountTokenEntity entity = tokenRepository.findByToken(token)
                .orElseThrow(() -> ApiException.validation("链接无效或已使用"));
        if (!expectedType.equals(entity.getType())) {
            throw ApiException.validation("链接类型不匹配");
        }
        if (entity.getUsedAt() != null) {
            throw ApiException.validation("链接已被使用，请重新申请");
        }
        if (entity.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.validation("链接已过期，请重新申请");
        }
        entity.setUsedAt(Instant.now());
        tokenRepository.save(entity);
        return entity;
    }
}
