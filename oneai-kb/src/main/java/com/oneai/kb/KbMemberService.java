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
 */
@Service
public class KbMemberService {

    private final KbMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final TenantMemberRepository tenantMemberRepository;
    private final KbService kbService;

    public KbMemberService(KbMemberRepository memberRepository, UserRepository userRepository,
                           TenantMemberRepository tenantMemberRepository, KbService kbService) {
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.tenantMemberRepository = tenantMemberRepository;
        this.kbService = kbService;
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
    public MemberView add(String tenantId, String kbId, AddMemberRequest request) {
        kbService.require(tenantId, kbId);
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
        member.setRole(normalizeRole(request.role()));
        member.setCreatedAt(Instant.now());
        memberRepository.save(member);
        return new MemberView(member.getId(), member.getUserId(), user.getEmail(),
                user.getDisplayName(), member.getRole(), member.getCreatedAt());
    }

    @Transactional
    public MemberView changeRole(String tenantId, String kbId, String memberId, String role) {
        kbService.require(tenantId, kbId);
        KbMemberEntity member = memberRepository.findByIdAndTenantId(memberId, tenantId)
                .orElseThrow(() -> ApiException.notFound("成员不存在"));
        member.setRole(normalizeRole(role));
        memberRepository.save(member);
        UserEntity user = userRepository.findById(member.getUserId()).orElse(null);
        return new MemberView(member.getId(), member.getUserId(),
                user == null ? "" : user.getEmail(), user == null ? "" : user.getDisplayName(),
                member.getRole(), member.getCreatedAt());
    }

    @Transactional
    public void remove(String tenantId, String kbId, String memberId) {
        kbService.require(tenantId, kbId);
        KbMemberEntity member = memberRepository.findByIdAndTenantId(memberId, tenantId)
                .orElseThrow(() -> ApiException.notFound("成员不存在"));
        memberRepository.delete(member);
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
