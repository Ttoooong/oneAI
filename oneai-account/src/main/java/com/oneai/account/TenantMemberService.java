package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.contract.auth.AuthDtos.InviteMemberRequest;
import com.oneai.contract.auth.AuthDtos.MemberView;
import com.oneai.dal.entity.TenantMemberEntity;
import com.oneai.dal.entity.UserEntity;
import com.oneai.dal.repo.TenantMemberRepository;
import com.oneai.dal.repo.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作空间成员与角色管理。
 *
 * <p>角色只有三级：OWNER（所有者，唯一且不可变更）、ADMIN（可管理成员与资源）、MEMBER（可使用资源）。
 * 邀请仅面向已注册账号，避免静默创建用户带来的安全与合规问题。
 */
@Service
public class TenantMemberService {

    private static final List<String> ASSIGNABLE_ROLES = List.of("ADMIN", "MEMBER");

    private final TenantMemberRepository memberRepository;
    private final UserRepository userRepository;

    public TenantMemberService(TenantMemberRepository memberRepository, UserRepository userRepository) {
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<MemberView> list(String tenantId) {
        List<TenantMemberEntity> members = memberRepository.findByTenantId(tenantId);
        Map<String, UserEntity> users = userRepository.findAllById(
                        members.stream().map(TenantMemberEntity::getUserId).toList()).stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        List<MemberView> result = new ArrayList<>();
        for (TenantMemberEntity member : members) {
            UserEntity user = users.get(member.getUserId());
            result.add(new MemberView(member.getId(), member.getUserId(),
                    user == null ? "" : user.getEmail(),
                    user == null ? "已注销用户" : user.getDisplayName(),
                    member.getRole(), member.getCreatedAt()));
        }
        result.sort((left, right) -> Integer.compare(roleWeight(left.role()), roleWeight(right.role())));
        return result;
    }

    @Transactional
    public MemberView invite(String tenantId, InviteMemberRequest request) {
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        String role = normalizeRole(request.role());
        UserEntity user = userRepository.findByEmail(email)
                .orElseThrow(() -> ApiException.notFound("该邮箱尚未注册，请先让对方注册账号"));
        if (memberRepository.findByTenantIdAndUserId(tenantId, user.getId()).isPresent()) {
            throw ApiException.conflict("该用户已是工作空间成员");
        }
        TenantMemberEntity member = new TenantMemberEntity();
        member.setId(UUID.randomUUID().toString());
        member.setTenantId(tenantId);
        member.setUserId(user.getId());
        member.setRole(role);
        member.setCreatedAt(Instant.now());
        memberRepository.save(member);
        return new MemberView(member.getId(), user.getId(), user.getEmail(), user.getDisplayName(),
                member.getRole(), member.getCreatedAt());
    }

    @Transactional
    public MemberView changeRole(String tenantId, String memberId, String role) {
        TenantMemberEntity member = require(tenantId, memberId);
        if ("OWNER".equals(member.getRole())) {
            throw ApiException.forbidden("不能变更所有者角色");
        }
        member.setRole(normalizeRole(role));
        memberRepository.save(member);
        UserEntity user = userRepository.findById(member.getUserId()).orElse(null);
        return new MemberView(member.getId(), member.getUserId(),
                user == null ? "" : user.getEmail(),
                user == null ? "已注销用户" : user.getDisplayName(),
                member.getRole(), member.getCreatedAt());
    }

    @Transactional
    public void remove(String tenantId, String memberId, String actorUserId) {
        TenantMemberEntity member = require(tenantId, memberId);
        if ("OWNER".equals(member.getRole())) {
            throw ApiException.forbidden("不能移除工作空间所有者");
        }
        if (member.getUserId().equals(actorUserId)) {
            throw ApiException.validation("不能移除自己，请让其他管理员操作");
        }
        memberRepository.delete(member);
    }

    private TenantMemberEntity require(String tenantId, String memberId) {
        return memberRepository.findById(memberId)
                .filter(member -> member.getTenantId().equals(tenantId))
                .orElseThrow(() -> ApiException.notFound("成员不存在"));
    }

    private static String normalizeRole(String role) {
        String value = role == null ? "MEMBER" : role.strip().toUpperCase(Locale.ROOT);
        if (!ASSIGNABLE_ROLES.contains(value)) {
            throw ApiException.validation("角色只能是 ADMIN 或 MEMBER");
        }
        return value;
    }

    private static int roleWeight(String role) {
        return switch (role == null ? "" : role) {
            case "OWNER" -> 0;
            case "ADMIN" -> 1;
            default -> 2;
        };
    }
}
