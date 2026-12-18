package com.oneai.kb;

import com.oneai.common.error.ApiException;
import com.oneai.dal.entity.KbMemberEntity;
import com.oneai.dal.repo.KbMemberRepository;
import org.springframework.stereotype.Component;

/**
 * 知识库成员权限校验。
 *
 * <p>知识库角色（OWNER / ADMIN / MEMBER / VIEWER）此前只写不读 —— 角色被存进
 * {@code oneai_kb_member} 却没有任何地方校验，任何租户成员都能给自己授予 OWNER。
 * 这里把角色真正用起来：变更成员、授予或撤销 OWNER 都需要知识库管理员权限。
 */
@Component
public class KbRoleGuard {

    private static final String OWNER = "OWNER";
    private static final String ADMIN = "ADMIN";

    private final KbMemberRepository memberRepository;

    public KbRoleGuard(KbMemberRepository memberRepository) {
        this.memberRepository = memberRepository;
    }

    /** 当前用户在该知识库中的角色；不是成员时抛 403。 */
    public String roleOf(String tenantId, String kbId, String userId) {
        if (userId == null || userId.isBlank()) {
            // 开放 API Key 调用没有具体用户，无法判定知识库角色
            throw ApiException.forbidden("该操作需要用户身份，不能通过开放 API Key 执行");
        }
        return memberRepository.findByTenantIdAndKbIdAndUserId(tenantId, kbId, userId)
                .map(KbMemberEntity::getRole)
                .orElseThrow(() -> ApiException.forbidden("你不是该知识库的成员"));
    }

    /** 要求知识库管理员（OWNER 或 ADMIN）。 */
    public void requireAdmin(String tenantId, String kbId, String userId) {
        String role = roleOf(tenantId, kbId, userId);
        if (!OWNER.equals(role) && !ADMIN.equals(role)) {
            throw ApiException.forbidden("需要知识库管理员权限");
        }
    }

    /** 要求知识库所有者（仅 OWNER）。授予或撤销 OWNER 只能用这个级别。 */
    public void requireOwner(String tenantId, String kbId, String userId) {
        String role = roleOf(tenantId, kbId, userId);
        if (!OWNER.equals(role)) {
            throw ApiException.forbidden("需要知识库所有者权限");
        }
    }
}
