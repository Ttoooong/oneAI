package com.oneai.dal.repo;

import com.oneai.dal.entity.ModelRouteEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModelRouteRepository extends JpaRepository<ModelRouteEntity, String> {

    List<ModelRouteEntity> findByTenantIdOrderByCreatedAtAsc(String tenantId);

    Optional<ModelRouteEntity> findByIdAndTenantId(String id, String tenantId);

    Optional<ModelRouteEntity> findFirstByTenantIdAndAliasAndEnabledTrue(String tenantId, String alias);

    boolean existsByTenantIdAndAlias(String tenantId, String alias);
}
