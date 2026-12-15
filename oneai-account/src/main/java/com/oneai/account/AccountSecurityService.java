package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.common.error.ErrorType;
import com.oneai.dal.entity.AccountTokenEntity;
import com.oneai.dal.entity.UserEntity;
import com.oneai.dal.repo.AccountTokenRepository;
import com.oneai.dal.repo.UserRepository;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账号安全：邮箱验证与找回密码。令牌一次性使用且带有效期。
 */
@Service
public class AccountSecurityService {

    private static final String TYPE_VERIFY = "EMAIL_VERIFY";
    private static final String TYPE_RESET = "PASSWORD_RESET";
    private static final String ALPHABET =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int TOKEN_LENGTH = 40;

    private final AccountTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final MailSender mailSender;
    private final String baseUrl;
    private final SecureRandom random = new SecureRandom();

    public AccountSecurityService(AccountTokenRepository tokenRepository, UserRepository userRepository,
                                  PasswordEncoder passwordEncoder, MailSender mailSender,
                                  @Value("${oneai.web.base-url:http://localhost:3000}") String baseUrl) {
        this.tokenRepository = tokenRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.mailSender = mailSender;
        this.baseUrl = baseUrl;
    }

    /** 无论邮箱是否存在都静默成功，避免账号枚举。 */
    @Transactional
    public void requestPasswordReset(String email) {
        userRepository.findByEmail(email.strip().toLowerCase(Locale.ROOT)).ifPresent(user -> {
            String token = issue(user.getId(), TYPE_RESET, Duration.ofMinutes(30));
            mailSender.send(user.getEmail(), "重置 oneAI 密码",
                    baseUrl + "/reset-password?token=" + token);
        });
    }

    @Transactional
    public void resetPassword(String token, String password) {
        AccountTokenEntity entity = require(token, TYPE_RESET);
        UserEntity user = userRepository.findById(entity.getUserId())
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        user.setPasswordHash(passwordEncoder.encode(password));
        userRepository.save(user);
        entity.setUsedAt(Instant.now());
        tokenRepository.save(entity);
    }

    /** 注册后发送验证邮件；发送失败不影响注册结果。 */
    @Transactional
    public void sendVerification(String userId) {
        userRepository.findById(userId).ifPresent(user -> {
            String token = issue(userId, TYPE_VERIFY, Duration.ofHours(48));
            mailSender.send(user.getEmail(), "验证你的 oneAI 邮箱",
                    baseUrl + "/verify-email?token=" + token);
        });
    }

    @Transactional
    public void verifyEmail(String token) {
        AccountTokenEntity entity = require(token, TYPE_VERIFY);
        UserEntity user = userRepository.findById(entity.getUserId())
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        user.setStatus("ACTIVE");
        userRepository.save(user);
        entity.setUsedAt(Instant.now());
        tokenRepository.save(entity);
    }

    private AccountTokenEntity require(String token, String type) {
        AccountTokenEntity entity = tokenRepository.findByTokenAndType(token, type)
                .orElseThrow(() -> ApiException.notFound("链接无效或已使用"));
        if (entity.getUsedAt() != null) {
            throw ApiException.conflict("链接已使用，请重新获取");
        }
        if (entity.getExpiresAt().isBefore(Instant.now())) {
            throw new ApiException(ErrorType.VALIDATION, "链接已过期，请重新获取");
        }
        return entity;
    }

    private String issue(String userId, String type, Duration ttl) {
        AccountTokenEntity entity = new AccountTokenEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setUserId(userId);
        entity.setType(type);
        entity.setToken(randomToken());
        entity.setExpiresAt(Instant.now().plus(ttl));
        entity.setCreatedAt(Instant.now());
        tokenRepository.save(entity);
        return entity.getToken();
    }

    private String randomToken() {
        StringBuilder sb = new StringBuilder(TOKEN_LENGTH);
        for (int i = 0; i < TOKEN_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
