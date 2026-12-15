package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.contract.auth.AuthDtos.AuthView;
import com.oneai.contract.auth.AuthDtos.LoginRequest;
import com.oneai.contract.auth.AuthDtos.MeView;
import com.oneai.contract.auth.AuthDtos.RegisterRequest;
import com.oneai.contract.auth.AuthDtos.TenantView;
import com.oneai.contract.auth.AuthDtos.UserView;
import com.oneai.contract.auth.AuthDtos.WorkspaceView;
import com.oneai.dal.entity.TenantEntity;
import com.oneai.dal.entity.TenantMemberEntity;
import com.oneai.dal.entity.UserEntity;
import com.oneai.dal.repo.TenantMemberRepository;
import com.oneai.dal.repo.TenantRepository;
import com.oneai.dal.repo.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 注册、登录与当前身份查询。
 */
@Service
public class AuthService {

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final TenantMemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TenantInviteService inviteService;
    private final AccountTokenService tokenService;
    private final MailSender mailSender;
    private final OAuthService oauthService;
    private final String webBaseUrl;

    public AuthService(TenantRepository tenantRepository, UserRepository userRepository,
                       TenantMemberRepository memberRepository, PasswordEncoder passwordEncoder,
                       JwtService jwtService, TenantInviteService inviteService,
                       AccountTokenService tokenService, MailSender mailSender,
                       OAuthService oauthService,
                       @org.springframework.beans.factory.annotation.Value("${oneai.web.base-url:http://localhost:5173}")
                       String webBaseUrl) {
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.inviteService = inviteService;
        this.tokenService = tokenService;
        this.mailSender = mailSender;
        this.oauthService = oauthService;
        this.webBaseUrl = webBaseUrl;
    }

    @Transactional
    public AuthView register(RegisterRequest request) {
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(email)) {
            throw ApiException.conflict("该邮箱已注册");
        }
        Instant now = Instant.now();

        // 带邀请 token 注册：加入邀请方的工作空间，不再创建新租户。
        var invite = request.inviteToken() == null || request.inviteToken().isBlank()
                ? null
                : inviteService.requireUsable(request.inviteToken().strip(), email);

        TenantEntity tenant;
        String role;
        if (invite != null) {
            tenant = tenantRepository.findById(invite.getTenantId())
                    .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
            role = invite.getRole();
        } else {
            if (request.tenantName() == null || request.tenantName().isBlank()) {
                throw ApiException.validation("请填写工作空间名称，或使用邀请链接加入已有工作空间");
            }
            tenant = new TenantEntity();
            tenant.setId(UUID.randomUUID().toString());
            tenant.setName(request.tenantName().strip());
            tenant.setSlug(uniqueSlug(request.tenantName()));
            tenant.setStatus("ACTIVE");
            tenant.setCreatedAt(now);
            tenantRepository.save(tenant);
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
            inviteService.consume(invite, user.getId());
        }

        String token = jwtService.issue(user.getId(), tenant.getId(), member.getRole());
        return new AuthView(token, toUserView(user, member.getRole()), toTenantView(tenant));
    }

    @Transactional(readOnly = true)
    public AuthView login(LoginRequest request) {
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        UserEntity user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(
                        com.oneai.common.error.ErrorType.UNAUTHORIZED, "邮箱或密码错误"));
        if (user.getPasswordHash() == null || !passwordEncoder.matches(request.password(),
                user.getPasswordHash())) {
            throw new ApiException(com.oneai.common.error.ErrorType.UNAUTHORIZED, "邮箱或密码错误");
        }
        TenantMemberEntity member = memberRepository.findByUserId(user.getId()).stream()
                .findFirst()
                .orElseThrow(() -> ApiException.forbidden("账号未加入任何工作空间"));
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

    /** 当前账号可访问的所有工作空间及角色，用于控制台切换器。 */
    @Transactional(readOnly = true)
    public List<WorkspaceView> workspaces(String userId) {
        List<WorkspaceView> result = new java.util.ArrayList<>();
        for (TenantMemberEntity member : memberRepository.findByUserId(userId)) {
            tenantRepository.findById(member.getTenantId()).ifPresent(tenant ->
                    result.add(new WorkspaceView(tenant.getId(), tenant.getName(), tenant.getSlug(),
                            member.getRole())));
        }
        return result;
    }

    /** 切换工作空间：重新签发绑定目标租户的 JWT。 */
    @Transactional(readOnly = true)
    public AuthView switchWorkspace(String userId, String tenantId) {
        TenantMemberEntity member = memberRepository.findByTenantIdAndUserId(tenantId, userId)
                .orElseThrow(() -> ApiException.forbidden("你不是该工作空间的成员"));
        TenantEntity tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        String token = jwtService.issue(user.getId(), tenant.getId(), member.getRole());
        return new AuthView(token, toUserView(user, member.getRole()), toTenantView(tenant));
    }

    /** 已登录用户凭邀请链接加入工作空间。 */
    @Transactional
    public AuthView acceptInvite(String userId, String inviteToken) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        var invite = inviteService.requireUsable(inviteToken, user.getEmail());
        if (memberRepository.findByTenantIdAndUserId(invite.getTenantId(), userId).isPresent()) {
            throw ApiException.conflict("你已经是该工作空间的成员");
        }
        TenantEntity tenant = tenantRepository.findById(invite.getTenantId())
                .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
        TenantMemberEntity member = new TenantMemberEntity();
        member.setId(UUID.randomUUID().toString());
        member.setTenantId(tenant.getId());
        member.setUserId(userId);
        member.setRole(invite.getRole());
        member.setCreatedAt(Instant.now());
        memberRepository.save(member);
        inviteService.consume(invite, userId);

        String token = jwtService.issue(user.getId(), tenant.getId(), member.getRole());
        return new AuthView(token, toUserView(user, member.getRole()), toTenantView(tenant));
    }

    /** 发送邮箱验证链接；邮箱不存在或已验证时不暴露任何差异。 */
    @Transactional
    public void requestEmailVerification(String email) {
        UserEntity user = userRepository.findByEmail(normalizeEmail(email)).orElse(null);
        if (user == null || user.isEmailVerified()) {
            return;
        }
        String token = tokenService.issue(user.getId(), AccountTokenService.EMAIL_VERIFY);
        mailSender.send(user.getEmail(), "验证你的 oneAI 邮箱",
                webBaseUrl + "/verify-email?token=" + token);
    }

    @Transactional
    public void verifyEmail(String token) {
        var entity = tokenService.consume(token, AccountTokenService.EMAIL_VERIFY);
        UserEntity user = userRepository.findById(entity.getUserId())
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        user.setEmailVerified(true);
        userRepository.save(user);
    }

    /** 找回密码：无论邮箱是否存在都返回成功，避免账号枚举。 */
    @Transactional
    public void forgotPassword(String email) {
        UserEntity user = userRepository.findByEmail(normalizeEmail(email)).orElse(null);
        if (user == null) {
            return;
        }
        String token = tokenService.issue(user.getId(), AccountTokenService.PASSWORD_RESET);
        mailSender.send(user.getEmail(), "重置你的 oneAI 密码",
                webBaseUrl + "/reset-password?token=" + token);
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {
        var entity = tokenService.consume(token, AccountTokenService.PASSWORD_RESET);
        UserEntity user = userRepository.findById(entity.getUserId())
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        if (!user.isEmailVerified()) {
            user.setEmailVerified(true);
        }
        userRepository.save(user);
    }

    /**
     * 第三方登录：按邮箱匹配已有账号，没有则自动创建用户与个人工作空间。
     */
    @Transactional
    public AuthView oauthLogin(String provider, String code) {
        OAuthUser oauthUser = oauthService.exchange(provider, code);
        String email = normalizeEmail(oauthUser.email());
        UserEntity user = userRepository.findByEmail(email).orElse(null);
        Instant now = Instant.now();
        if (user == null) {
            user = new UserEntity();
            user.setId(UUID.randomUUID().toString());
            user.setEmail(email);
            user.setPasswordHash(null);
            user.setEmailVerified(true);
            user.setDisplayName(oauthUser.displayName() == null || oauthUser.displayName().isBlank()
                    ? email.substring(0, email.indexOf('@')) : oauthUser.displayName());
            user.setStatus("ACTIVE");
            user.setCreatedAt(now);
            userRepository.save(user);
        }

        TenantMemberEntity member = memberRepository.findByUserId(user.getId()).stream()
                .findFirst().orElse(null);
        if (member == null) {
            TenantEntity tenant = new TenantEntity();
            tenant.setId(UUID.randomUUID().toString());
            String tenantName = (user.getDisplayName() == null ? "个人" : user.getDisplayName()) + "的空间";
            tenant.setName(tenantName);
            tenant.setSlug(uniqueSlug(tenantName));
            tenant.setStatus("ACTIVE");
            tenant.setCreatedAt(now);
            tenantRepository.save(tenant);

            member = new TenantMemberEntity();
            member.setId(UUID.randomUUID().toString());
            member.setTenantId(tenant.getId());
            member.setUserId(user.getId());
            member.setRole("OWNER");
            member.setCreatedAt(now);
            memberRepository.save(member);
        }
        TenantEntity tenant = tenantRepository.findById(member.getTenantId())
                .orElseThrow(() -> ApiException.notFound("工作空间不存在"));
        String token = jwtService.issue(user.getId(), tenant.getId(), member.getRole());
        return new AuthView(token, toUserView(user, member.getRole()), toTenantView(tenant));
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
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
