package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.contract.auth.AuthDtos.CreateInviteRequest;
import com.oneai.contract.auth.AuthDtos.InviteLinkView;
import com.oneai.contract.auth.AuthDtos.InvitePreviewView;
import com.oneai.dal.entity.TenantEntity;
import com.oneai.dal.entity.TenantInviteEntity;
import com.oneai.dal.repo.TenantInviteRepository;
import com.oneai.dal.repo.TenantRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作空间邀请链接：创建、预览、校验与核销。
 *
 * <p>邀请链接面向可能尚未注册的用户，因此不能只支持「按邮箱邀请已注册用户」；
 * 链接本身带角色与有效期，可选限定邮箱，注册或登录后凭 token 加入工作空间。
 */
@Service
public class TenantInviteService {

    private static final int DEFAULT_EXPIRES_DAYS = 7;
    private static final int MAX_EXPIRES_DAYS = 30;

    private final TenantInviteRepository inviteRepository;
    private final TenantRepository tenantRepository;

    public TenantInviteService(TenantInviteRepository inviteRepository, TenantRepository tenantRepository) {
        this.inviteRepository = inviteRepository;
        this.tenantRepository = tenantRepository;
    }

    @Transactional
    public InviteLinkView create(String tenantId, String userId, CreateInviteRequest request) {
        TenantEntity tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
        String role = normalizeRole(request == null ? null : request.role());
        String email = request == null || request.email() == null || request.email().isBlank()
                ? null : request.email().strip().toLowerCase(Locale.ROOT);
        int days = request == null || request.expiresInDays() == null
                ? DEFAULT_EXPIRES_DAYS : Math.max(1, Math.min(MAX_EXPIRES_DAYS, request.expiresInDays()));

        TenantInviteEntity entity = new TenantInviteEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setEmail(email);
        entity.setRole(role);
        entity.setToken(randomToken());
        entity.setCreatedBy(userId);
        entity.setExpiresAt(Instant.now().plus(Duration.ofDays(days)));
        entity.setCreatedAt(Instant.now());
        inviteRepository.save(entity);
        return toView(entity, tenant.getName());
    }

    @Transactional(readOnly = true)
    public List<InviteLinkView> list(String tenantId) {
        TenantEntity tenant = tenantRepository.findById(tenantId).orElse(null);
        String tenantName = tenant == null ? "" : tenant.getName();
        return inviteRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(entity -> toView(entity, tenantName))
                .toList();
    }

    @Transactional
    public void revoke(String tenantId, String inviteId) {
        TenantInviteEntity entity = inviteRepository.findById(inviteId)
                .filter(item -> item.getTenantId().equals(tenantId))
                .orElseThrow(() -> ApiException.notFound("邀请不存在"));
        inviteRepository.delete(entity);
    }

    /** 公开预览：链接失效时也返回 200，由 valid/reason 告知前端，避免暴露过多状态码语义。 */
    @Transactional(readOnly = true)
    public InvitePreviewView preview(String token) {
        TenantInviteEntity entity = inviteRepository.findByToken(token).orElse(null);
        if (entity == null) {
            return new InvitePreviewView("", "", "", false, "邀请链接不存在或已被删除", null);
        }
        TenantEntity tenant = tenantRepository.findById(entity.getTenantId()).orElse(null);
        String reason = invalidReason(entity);
        return new InvitePreviewView(tenant == null ? "" : tenant.getName(), entity.getEmail(),
                entity.getRole(), reason == null, reason, entity.getExpiresAt());
    }

    /**
     * 校验并返回可用的邀请；邮箱不匹配时拒绝，避免链接被转发给非预期用户。
     */
    @Transactional(readOnly = true)
    public TenantInviteEntity requireUsable(String token, String email) {
        TenantInviteEntity entity = inviteRepository.findByToken(token)
                .orElseThrow(() -> ApiException.notFound("邀请链接不存在或已被删除"));
        String reason = invalidReason(entity);
        if (reason != null) {
            throw ApiException.validation(reason);
        }
        if (entity.getEmail() != null && email != null
                && !entity.getEmail().equalsIgnoreCase(email.strip())) {
            throw ApiException.forbidden("该邀请链接限定邮箱 " + entity.getEmail() + " 使用");
        }
        return entity;
    }

    @Transactional
    public TenantInviteEntity consume(TenantInviteEntity entity, String userId) {
        if (entity.getUsedAt() != null) {
            throw ApiException.conflict("邀请链接已被使用");
        }
        entity.setUsedAt(Instant.now());
        entity.setUsedBy(userId);
        inviteRepository.save(entity);
        return entity;
    }

    private static String invalidReason(TenantInviteEntity entity) {
        if (entity.getUsedAt() != null) {
            return "邀请链接已被使用";
        }
        if (entity.getExpiresAt() != null && entity.getExpiresAt().isBefore(Instant.now())) {
            return "邀请链接已过期";
        }
        return null;
    }

    private static String normalizeRole(String role) {
        String value = role == null || role.isBlank() ? "MEMBER" : role.strip().toUpperCase(Locale.ROOT);
        if (!"ADMIN".equals(value) && !"MEMBER".equals(value)) {
            throw ApiException.validation("邀请角色只能是 ADMIN 或 MEMBER");
        }
        return value;
    }

    private static String randomToken() {
        try {
            byte[] bytes = new byte[24];
            java.security.SecureRandom random = new java.security.SecureRandom();
            random.nextBytes(bytes);
            return HexFormat.of().formatHex(bytes);
        } catch (RuntimeException ex) {
            return UUID.randomUUID().toString().replace("-", "");
        }
    }

    private static InviteLinkView toView(TenantInviteEntity entity, String tenantName) {
        // 邀请路径由前端路由拼接；这里只给相对路径，避免依赖外部域名配置。
        String path = "/register?invite=" + entity.getToken();
        String maskedEmail = entity.getEmail();
        if (maskedEmail != null && maskedEmail.contains("@")) {
            int at = maskedEmail.indexOf('@');
            String name = maskedEmail.substring(0, at);
            maskedEmail = (name.length() <= 2 ? name.charAt(0) + "*" : name.substring(0, 2) + "***")
                    + maskedEmail.substring(at);
        }
        return new InviteLinkView(entity.getId(), maskedEmail, entity.getRole(), entity.getToken(), path,
                entity.getExpiresAt(), entity.getUsedAt(), entity.getCreatedAt());
    }
}
