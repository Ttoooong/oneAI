package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.contract.auth.AuthDtos.AuthView;
import com.oneai.contract.auth.AuthDtos.LoginRequest;
import com.oneai.contract.auth.AuthDtos.MeView;
import com.oneai.contract.auth.AuthDtos.RegisterRequest;
import com.oneai.contract.auth.AuthDtos.TenantView;
import com.oneai.contract.auth.AuthDtos.UserView;
import com.oneai.dal.entity.TenantEntity;
import com.oneai.dal.entity.TenantInviteEntity;
import com.oneai.dal.entity.TenantMemberEntity;
import com.oneai.dal.entity.UserEntity;
import com.oneai.dal.repo.TenantInviteRepository;
import com.oneai.dal.repo.TenantMemberRepository;
import com.oneai.dal.repo.TenantRepository;
import com.oneai.dal.repo.UserRepository;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 注册、登录与当前身份查询。
 *
 * <p>注册支持两种入口：新建工作空间（成为 OWNER），或携带邀请 token 加入已有工作空间。
 * 登录固定使用第一个已加入的工作空间，之后可以通过切换接口重新签发 JWT。
 */
@Service
public class AuthService {

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final TenantMemberRepository memberRepository;
    private final TenantInviteRepository inviteRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AccountSecurityService accountSecurityService;
    private final AuthRateLimiter rateLimiter;

    public AuthService(TenantRepository tenantRepository, UserRepository userRepository,
                       TenantMemberRepository memberRepository, TenantInviteRepository inviteRepository,
                       PasswordEncoder passwordEncoder, JwtService jwtService,
                       AccountSecurityService accountSecurityService,
                       AuthRateLimiter rateLimiter) {
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.memberRepository = memberRepository;
        this.inviteRepository = inviteRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.accountSecurityService = accountSecurityService;
        this.rateLimiter = rateLimiter;
    }

    @Transactional
    public AuthView register(RegisterRequest request) {
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(email)) {
            throw ApiException.conflict("该邮箱已注册");
        }
        TenantInviteEntity invite = resolveInvite(request.inviteToken(), email);
        Instant now = Instant.now();

        TenantEntity tenant;
        String role;
        if (invite != null) {
            tenant = tenantRepository.findById(invite.getTenantId())
                    .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
            role = invite.getRole();
        } else {
            if (request.tenantName() == null || request.tenantName().isBlank()) {
                throw ApiException.validation("请填写工作空间名称");
            }
            tenant = createTenant(request.tenantName().strip(), now);
            role = "OWNER";
        }

        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID().toString());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(email.substring(0, email.indexOf('@')));
        user.setStatus("ACTIVE");
        user.setCreatedAt(now);
        userRepository.save(user);

        TenantMemberEntity member = new TenantMemberEntity();
        member.setId(UUID.randomUUID().toString());
        member.setTenantId(tenant.getId());
        member.setUserId(user.getId());
        member.setRole(role);
        member.setCreatedAt(now);
        memberRepository.save(member);

        if (invite != null) {
            invite.setStatus("ACCEPTED");
            inviteRepository.save(invite);
        }
        accountSecurityService.sendVerification(user.getId());

        String token = jwtService.issue(user.getId(), tenant.getId(), member.getRole());
        return new AuthView(token, toUserView(user, member.getRole()), toTenantView(tenant));
    }

    @Transactional(readOnly = true)
    public AuthView login(LoginRequest request) {
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        // 先看这个账号是否因为连续失败而被暂时限制
        rateLimiter.checkAccount(email);
        UserEntity user = userRepository.findByEmail(email).orElse(null);
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            // 只统计失败：否则知道合法邮箱的人就能把账号锁死
            rateLimiter.recordFailure(email);
            throw new ApiException(com.oneai.common.error.ErrorType.UNAUTHORIZED, "邮箱或密码错误");
        }
        rateLimiter.resetFailures(email);
        TenantMemberEntity member = memberRepository.findByUserId(user.getId()).stream()
                .findFirst()
                .orElseThrow(() -> ApiException.forbidden("账号未加入任何工作空间"));
        TenantEntity tenant = tenantRepository.findById(member.getTenantId())
                .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
        String token = jwtService.issue(user.getId(), tenant.getId(), member.getRole());
        return new AuthView(token, toUserView(user, member.getRole()), toTenantView(tenant));
    }

    /** 第三方登录：按邮箱查找或创建账号，没有工作空间时自动建立个人空间。 */
    @Transactional
    public AuthView oauthLogin(String email, String displayName) {
        Instant now = Instant.now();
        UserEntity user = userRepository.findByEmail(email).orElseGet(() -> {
            UserEntity created = new UserEntity();
            created.setId(UUID.randomUUID().toString());
            created.setEmail(email);
            // 第三方登录账号不设置可登录密码，只能通过 OAuth 进入
            created.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
            created.setDisplayName(displayName == null || displayName.isBlank()
                    ? email.substring(0, email.indexOf('@')) : displayName);
            created.setStatus("ACTIVE");
            created.setCreatedAt(now);
            return userRepository.save(created);
        });

        TenantMemberEntity member = memberRepository.findByUserId(user.getId()).stream().findFirst()
                .orElseGet(() -> {
                    TenantEntity tenant = createTenant(user.getDisplayName() + " 的工作空间", now);
                    TenantMemberEntity created = new TenantMemberEntity();
                    created.setId(UUID.randomUUID().toString());
                    created.setTenantId(tenant.getId());
                    created.setUserId(user.getId());
                    created.setRole("OWNER");
                    created.setCreatedAt(now);
                    return memberRepository.save(created);
                });
        TenantEntity tenant = tenantRepository.findById(member.getTenantId())
                .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
        String token = jwtService.issue(user.getId(), tenant.getId(), member.getRole());
        return new AuthView(token, toUserView(user, member.getRole()), toTenantView(tenant));
    }

    @Transactional(readOnly = true)
    public MeView me(String userId, String tenantId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        TenantEntity tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
        String role = memberRepository.findByTenantIdAndUserId(tenantId, userId)
                .map(TenantMemberEntity::getRole)
                .orElse("MEMBER");
        return new MeView(toUserView(user, role), toTenantView(tenant));
    }

    private TenantInviteEntity resolveInvite(String token, String email) {
        if (token == null || token.isBlank()) {
            return null;
        }
        TenantInviteEntity invite = inviteRepository.findByToken(token.strip())
                .orElseThrow(() -> ApiException.notFound("邀请链接不存在"));
        if (!"PENDING".equals(invite.getStatus())) {
            throw ApiException.conflict("邀请链接已使用或已撤销");
        }
        if (invite.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.conflict("邀请链接已过期");
        }
        if (invite.getEmail() != null && !invite.getEmail().equals(email)) {
            throw ApiException.forbidden("该邀请链接指定了其他邮箱");
        }
        return invite;
    }

    private TenantEntity createTenant(String name, Instant now) {
        TenantEntity tenant = new TenantEntity();
        tenant.setId(UUID.randomUUID().toString());
        tenant.setName(name);
        tenant.setSlug(uniqueSlug(name));
        tenant.setStatus("ACTIVE");
        tenant.setCreatedAt(now);
        return tenantRepository.save(tenant);
    }

    private String uniqueSlug(String tenantName) {
        String base = tenantName.strip().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        if (base.isEmpty()) {
            base = "workspace";
        }
        if (base.length() > 40) {
            base = base.substring(0, 40);
        }
        String candidate = base;
        int attempt = 0;
        while (tenantRepository.existsBySlug(candidate)) {
            attempt++;
            candidate = base + "-" + UUID.randomUUID().toString().substring(0, 6);
            if (attempt > 5) {
                throw ApiException.conflict("工作空间标识生成失败，请更换名称");
            }
        }
        return candidate;
    }

    private static UserView toUserView(UserEntity user, String role) {
        return new UserView(user.getId(), user.getEmail(), user.getDisplayName(), role);
    }

    private static TenantView toTenantView(TenantEntity tenant) {
        return new TenantView(tenant.getId(), tenant.getName(), tenant.getSlug());
    }
}
