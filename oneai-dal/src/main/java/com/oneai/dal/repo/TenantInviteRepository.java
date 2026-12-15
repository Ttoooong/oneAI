package com.oneai.dal.repo;

import com.oneai.dal.entity.TenantInviteEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantInviteRepository extends JpaRepository<TenantInviteEntity, String> {

    Optional<TenantInviteEntity> findByToken(String token);

    List<TenantInviteEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<TenantInviteEntity> findByIdAndTenantId(String id, String tenantId);
}
