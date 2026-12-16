package com.oneai.dal.repo;

import com.oneai.dal.entity.ModelProviderEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModelProviderRepository extends JpaRepository<ModelProviderEntity, String> {

    List<ModelProviderEntity> findByTenantIdOrderByCreatedAtAsc(String tenantId);

    Optional<ModelProviderEntity> findByIdAndTenantId(String id, String tenantId);

    boolean existsByTenantIdAndName(String tenantId, String name);
}
