package com.oneai.dal.repo;

import com.oneai.dal.entity.TenantMemberEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantMemberRepository extends JpaRepository<TenantMemberEntity, String> {

    Optional<TenantMemberEntity> findByTenantIdAndUserId(String tenantId, String userId);

    List<TenantMemberEntity> findByUserId(String userId);

    List<TenantMemberEntity> findByTenantId(String tenantId);
}
