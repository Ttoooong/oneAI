package com.oneai.kb;

import com.oneai.common.error.ApiException;
import com.oneai.contract.kb.KbDtos.AddMemberRequest;
import com.oneai.contract.kb.KbDtos.MemberView;
import com.oneai.dal.entity.KbMemberEntity;
import com.oneai.dal.entity.UserEntity;
import com.oneai.dal.repo.KbMemberRepository;
import com.oneai.dal.repo.TenantMemberRepository;
import com.oneai.dal.repo.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 知识库成员：按邮箱把同租户用户加入知识库，并授予 OWNER / ADMIN / MEMBER / VIEWER 角色。
 *
 * <p>成员增删与角色变更需要知识库管理员权限；授予或撤销 OWNER 还需要当前用户本身就是 OWNER。
 */
@Service
public class KbMemberService {

    private final KbMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final TenantMemberRepository tenantMemberRepository;
    private final KbService kbService;
    private final KbRoleGuard roleGuard;

    public KbMemberService(KbMemberRepository memberRepository, UserRepository userRepository,
                           TenantMemberRepository tenantMemberRepository, KbService kbService,
                           KbRoleGuard roleGuard) {
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.tenantMemberRepository = tenantMemberRepository;
        this.kbService = kbService;
        this.roleGuard = roleGuard;
    }

    @Transactional(readOnly = true)
    public List<MemberView> list(String tenantId, String kbId) {
        kbService.require(tenantId, kbId);
        List<MemberView> result = new ArrayList<>();
        for (KbMemberEntity member : memberRepository.findByTenantIdAndKbIdOrderByCreatedAtAsc(tenantId, kbId)) {
            Optional<UserEntity> user = userRepository.findById(member.getUserId());
            result.add(new MemberView(member.getId(), member.getUserId(),
                    user.map(UserEntity::getEmail).orElse("已离开的成员"),
                    user.map(UserEntity::getDisplayName).orElse(""),
                    member.getRole(), member.getCreatedAt()));
        }
        return result;
    }

    @Transactional
    public MemberView add(String tenantId, String kbId, String actorUserId, AddMemberRequest request) {
        kbService.require(tenantId, kbId);
        roleGuard.requireAdmin(tenantId, kbId, actorUserId);
        String role = normalizeRole(request.role());
        // 授予 OWNER 只有当前所有者能做，避免管理员把所有者权限扩散出去
        if ("OWNER".equals(role)) {
            roleGuard.requireOwner(tenantId, kbId, actorUserId);
        }
        UserEntity user = userRepository.findByEmail(request.email().strip().toLowerCase())
                .orElseThrow(() -> ApiException.notFound("该邮箱还没有注册"));
        if (tenantMemberRepository.findByTenantIdAndUserId(tenantId, user.getId()).isEmpty()) {
            throw ApiException.validation("只能添加同一租户下的成员");
        }
        if (memberRepository.findByTenantIdAndKbIdAndUserId(tenantId, kbId, user.getId()).isPresent()) {
            throw ApiException.conflict("该成员已在知识库中");
        }
        KbMemberEntity member = new KbMemberEntity();
        member.setId(UUID.randomUUID().toString());
        member.setTenantId(tenantId);
        member.setKbId(kbId);
        member.setUserId(user.getId());
        member.setRole(role);
        member.setCreatedAt(Instant.now());
        memberRepository.save(member);
        return new MemberView(member.getId(), member.getUserId(), user.getEmail(),
                user.getDisplayName(), member.getRole(), member.getCreatedAt());
    }

    @Transactional
    public MemberView changeRole(String tenantId, String kbId, String actorUserId,
                                  String memberId, String role) {
        kbService.require(tenantId, kbId);
        roleGuard.requireAdmin(tenantId, kbId, actorUserId);
        KbMemberEntity member = memberRepository.findByIdAndTenantId(memberId, tenantId)
                .orElseThrow(() -> ApiException.notFound("成员不存在"));
        if (!member.getKbId().equals(kbId)) {
            throw ApiException.notFound("成员不存在");
        }
        String nextRole = normalizeRole(role);
        boolean changesOwnership = "OWNER".equals(nextRole) || "OWNER".equals(member.getRole());
        if (changesOwnership) {
            roleGuard.requireOwner(tenantId, kbId, actorUserId);
        }
        member.setRole(nextRole);
        memberRepository.save(member);
        UserEntity user = userRepository.findById(member.getUserId()).orElse(null);
        return new MemberView(member.getId(), member.getUserId(),
                user == null ? "" : user.getEmail(), user == null ? "" : user.getDisplayName(),
                member.getRole(), member.getCreatedAt());
    }

    @Transactional
    public void remove(String tenantId, String kbId, String actorUserId, String memberId) {
        kbService.require(tenantId, kbId);
        roleGuard.requireAdmin(tenantId, kbId, actorUserId);
        KbMemberEntity member = memberRepository.findByIdAndTenantId(memberId, tenantId)
                .orElseThrow(() -> ApiException.notFound("成员不存在"));
        if (!member.getKbId().equals(kbId)) {
            throw ApiException.notFound("成员不存在");
        }
        // 不允许把最后一个所有者移出，否则知识库将无人能管理成员与角色
        if ("OWNER".equals(member.getRole()) && countOwners(tenantId, kbId) <= 1) {
            throw ApiException.validation("知识库至少需要保留一个所有者");
        }
        memberRepository.delete(member);
    }

    private long countOwners(String tenantId, String kbId) {
        return memberRepository.findByTenantIdAndKbIdOrderByCreatedAtAsc(tenantId, kbId).stream()
                .filter(member -> "OWNER".equals(member.getRole()))
                .count();
    }

    private static String normalizeRole(String role) {
        if (role == null || role.isBlank()) {
            return "MEMBER";
        }
        String value = role.strip().toUpperCase();
        return switch (value) {
            case "OWNER", "ADMIN", "MEMBER", "VIEWER" -> value;
            default -> "MEMBER";
        };
    }
}
