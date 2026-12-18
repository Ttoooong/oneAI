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

    /**
     * 供静态调用方（{@link AuthContext}）使用的实例。
     *
     * <p>{@code AuthContext} 是静态上下文持有者，注入 Spring Bean 不方便；
     * 这里在容器启动时把自身注册进来，避免为了读一次成员表就去改 16 处调用点。
     */
    private static volatile MemberGuard instance;

    private final TenantMemberRepository memberRepository;

    public MemberGuard(TenantMemberRepository memberRepository) {
        this.memberRepository = memberRepository;
        instance = this;
    }

    /** 静态入口：容器尚未就绪时明确报错，而不是静默放行。 */
    public static void requireAdminFor(String tenantId, String userId) {
        MemberGuard guard = instance;
        if (guard == null) {
            throw new IllegalStateException("MemberGuard 尚未初始化");
        }
        guard.checkAdmin(tenantId, userId);
    }

    public String roleOf(String tenantId, String userId) {
        return memberRepository.findByTenantIdAndUserId(tenantId, userId)
                .map(TenantMemberEntity::getRole)
                .orElseThrow(() -> ApiException.forbidden("你不是该工作空间的成员"));
    }

    public void requireAdmin(String tenantId, String userId) {
        checkAdmin(tenantId, userId);
    }

    private void checkAdmin(String tenantId, String userId) {
        String role = roleOf(tenantId, userId);
        if (!"OWNER".equals(role) && !"ADMIN".equals(role)) {
            throw ApiException.forbidden("需要管理员权限");
        }
    }

    public List<TenantMemberEntity> memberships(String userId) {
        return memberRepository.findByUserId(userId);
    }
}
