package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.dal.entity.TenantMemberEntity;
import com.oneai.dal.repo.TenantMemberRepository;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 工作空间成员权限校验。OWNER / ADMIN 视为管理员。
 */
@Component
public class MemberGuard {

    private final TenantMemberRepository memberRepository;

    public MemberGuard(TenantMemberRepository memberRepository) {
        this.memberRepository = memberRepository;
    }

    public String roleOf(String tenantId, String userId) {
        return memberRepository.findByTenantIdAndUserId(tenantId, userId)
                .map(TenantMemberEntity::getRole)
                .orElseThrow(() -> ApiException.forbidden("你不是该工作空间的成员"));
    }

    public void requireAdmin(String tenantId, String userId) {
        String role = roleOf(tenantId, userId);
        if (!"OWNER".equals(role) && !"ADMIN".equals(role)) {
            throw ApiException.forbidden("需要管理员权限");
        }
    }

    public List<TenantMemberEntity> memberships(String userId) {
        return memberRepository.findByUserId(userId);
    }
}
