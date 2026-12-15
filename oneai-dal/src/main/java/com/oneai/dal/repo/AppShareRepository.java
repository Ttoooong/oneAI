package com.oneai.dal.repo;

import com.oneai.dal.entity.AppShareEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 应用分享仓储。
 */
public interface AppShareRepository extends JpaRepository<AppShareEntity, String> {

    Optional<AppShareEntity> findByToken(String token);

    List<AppShareEntity> findByTenantIdAndAppIdOrderByCreatedAtDesc(String tenantId, String appId);

    Optional<AppShareEntity> findByIdAndTenantIdAndAppId(String id, String tenantId, String appId);
}
