package com.oneai.dal.repo;

import com.oneai.dal.entity.QuotaPolicyEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuotaPolicyRepository extends JpaRepository<QuotaPolicyEntity, String> {

    List<QuotaPolicyEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    List<QuotaPolicyEntity> findByTenantIdAndEnabledTrue(String tenantId);

    Optional<QuotaPolicyEntity> findByIdAndTenantId(String id, String tenantId);
}
