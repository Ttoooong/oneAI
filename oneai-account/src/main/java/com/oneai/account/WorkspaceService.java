package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.contract.auth.AuthDtos.AuthView;
import com.oneai.contract.auth.AuthDtos.TenantView;
import com.oneai.contract.auth.AuthDtos.UserView;
import com.oneai.contract.tenant.TenantDtos.CreateInviteRequest;
import com.oneai.contract.tenant.TenantDtos.InvitePreviewView;
import com.oneai.contract.tenant.TenantDtos.InviteView;
import com.oneai.contract.tenant.TenantDtos.WorkspaceView;
import com.oneai.dal.entity.TenantEntity;
import com.oneai.dal.entity.TenantInviteEntity;
import com.oneai.dal.entity.TenantMemberEntity;
import com.oneai.dal.entity.UserEntity;
import com.oneai.dal.repo.TenantInviteRepository;
import com.oneai.dal.repo.TenantMemberRepository;
import com.oneai.dal.repo.TenantRepository;
import com.oneai.dal.repo.UserRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 多工作空间：邀请链接、接受邀请、工作空间列表与切换。
 *
 * <p>切换工作空间不是改数据库状态，而是用目标租户重新签发 JWT，
 * 这样每个请求仍然只属于一个租户，不会出现跨租户数据泄漏。
 */
@Service
public class WorkspaceService {

    private static final String ALPHABET =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int TOKEN_LENGTH = 36;

    private final TenantInviteRepository inviteRepository;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final TenantMemberRepository memberRepository;
    private final MemberGuard memberGuard;
    private final JwtService jwtService;
    private final SecureRandom random = new SecureRandom();

    public WorkspaceService(TenantInviteRepository inviteRepository, TenantRepository tenantRepository,
                            UserRepository userRepository, TenantMemberRepository memberRepository,
                            MemberGuard memberGuard, JwtService jwtService) {
        this.inviteRepository = inviteRepository;
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.memberRepository = memberRepository;
        this.memberGuard = memberGuard;
        this.jwtService = jwtService;
    }

    @Transactional
    public InviteView createInvite(String tenantId, String userId, CreateInviteRequest request) {
        memberGuard.requireAdmin(tenantId, userId);
        String role = normalizeRole(request.role());
        int days = request.expireDays() == null ? 7 : Math.max(1, Math.min(90, request.expireDays()));
        Instant now = Instant.now();

        TenantInviteEntity entity = new TenantInviteEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setEmail(request.email() == null || request.email().isBlank()
                ? null : request.email().strip().toLowerCase(Locale.ROOT));
        entity.setRole(role);
        entity.setToken(randomToken());
        entity.setStatus("PENDING");
        entity.setCreatedBy(userId);
        entity.setExpiresAt(now.plus(days, ChronoUnit.DAYS));
        entity.setCreatedAt(now);
        inviteRepository.save(entity);
        String tenantName = tenantRepository.findById(tenantId).map(TenantEntity::getName).orElse("");
        return toView(entity, tenantName);
    }

    @Transactional(readOnly = true)
    public List<InviteView> listInvites(String tenantId, String userId) {
        memberGuard.requireAdmin(tenantId, userId);
        String tenantName = tenantRepository.findById(tenantId).map(TenantEntity::getName).orElse("");
        return inviteRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(entity -> toView(entity, tenantName))
                .toList();
    }

    @Transactional
    public void revokeInvite(String tenantId, String userId, String inviteId) {
        memberGuard.requireAdmin(tenantId, userId);
        TenantInviteEntity entity = inviteRepository.findByIdAndTenantId(inviteId, tenantId)
                .orElseThrow(() -> ApiException.notFound("邀请不存在"));
        entity.setStatus("REVOKED");
        inviteRepository.save(entity);
    }

    /** 公开预览：未登录也能看到被邀请加入哪个工作空间。 */
    @Transactional(readOnly = true)
    public InvitePreviewView preview(String token) {
        TenantInviteEntity invite = requireValid(token);
        TenantEntity tenant = tenantRepository.findById(invite.getTenantId())
                .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
        return new InvitePreviewView(tenant.getName(), invite.getEmail(), invite.getRole(),
                invite.getStatus(), invite.getExpiresAt());
    }

    /** 已登录用户接受邀请，返回切换后的登录态。 */
    @Transactional
    public AuthView accept(String userId, String token) {
        TenantInviteEntity invite = requireValid(token);
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        if (invite.getEmail() != null && !invite.getEmail().equals(user.getEmail())) {
            throw ApiException.forbidden("该邀请链接指定了其他邮箱");
        }
        TenantEntity tenant = tenantRepository.findById(invite.getTenantId())
                .orElseThrow(() -> ApiException.notFound("工作空间不存在"));

        TenantMemberEntity member = memberRepository.findByTenantIdAndUserId(tenant.getId(), userId)
                .orElseGet(() -> {
                    TenantMemberEntity created = new TenantMemberEntity();
                    created.setId(UUID.randomUUID().toString());
                    created.setTenantId(tenant.getId());
                    created.setUserId(userId);
                    created.setRole(invite.getRole());
                    created.setCreatedAt(Instant.now());
                    return memberRepository.save(created);
                });

        invite.setStatus("ACCEPTED");
        inviteRepository.save(invite);
        return authView(user, tenant, member.getRole());
    }

    @Transactional(readOnly = true)
    public List<WorkspaceView> workspaces(String userId, String currentTenantId) {
        List<WorkspaceView> result = new ArrayList<>();
        for (TenantMemberEntity member : memberRepository.findByUserId(userId)) {
            tenantRepository.findById(member.getTenantId()).ifPresent(tenant ->
                    result.add(new WorkspaceView(tenant.getId(), tenant.getName(), tenant.getSlug(),
                            member.getRole(), tenant.getId().equals(currentTenantId))));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public AuthView switchTenant(String userId, String tenantId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        TenantEntity tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
        TenantMemberEntity member = memberRepository.findByTenantIdAndUserId(tenantId, userId)
                .orElseThrow(() -> ApiException.forbidden("你不是该工作空间的成员"));
        return authView(user, tenant, member.getRole());
    }

    private TenantInviteEntity requireValid(String token) {
        TenantInviteEntity invite = inviteRepository.findByToken(token)
                .orElseThrow(() -> ApiException.notFound("邀请链接不存在"));
        if (!"PENDING".equals(invite.getStatus())) {
            throw ApiException.conflict("邀请链接已使用或已撤销");
        }
        if (invite.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.conflict("邀请链接已过期");
        }
        return invite;
    }

    private AuthView authView(UserEntity user, TenantEntity tenant, String role) {
        String token = jwtService.issue(user.getId(), tenant.getId(), role);
        return new AuthView(token, new UserView(user.getId(), user.getEmail(), user.getDisplayName(), role),
                new TenantView(tenant.getId(), tenant.getName(), tenant.getSlug()));
    }

    private static String normalizeRole(String role) {
        String value = role == null || role.isBlank() ? "MEMBER" : role.strip().toUpperCase(Locale.ROOT);
        if (!"MEMBER".equals(value) && !"ADMIN".equals(value)) {
            throw ApiException.validation("邀请角色只能是 MEMBER 或 ADMIN");
        }
        return value;
    }

    private String randomToken() {
        StringBuilder sb = new StringBuilder(TOKEN_LENGTH);
        for (int i = 0; i < TOKEN_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    private static InviteView toView(TenantInviteEntity entity, String tenantName) {
        String status = "PENDING".equals(entity.getStatus()) && entity.getExpiresAt().isBefore(Instant.now())
                ? "EXPIRED" : entity.getStatus();
        return new InviteView(entity.getId(), entity.getToken(), entity.getTenantId(), tenantName,
                entity.getEmail(), entity.getRole(), status, entity.getExpiresAt(), entity.getCreatedAt());
    }
}
