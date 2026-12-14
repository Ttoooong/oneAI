package com.oneai.dal.repo;

import com.oneai.dal.entity.AppEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppRepository extends JpaRepository<AppEntity, String> {

    List<AppEntity> findByTenantIdOrderByUpdatedAtDesc(String tenantId);

    List<AppEntity> findByTenantIdAndTypeOrderByUpdatedAtDesc(String tenantId, String type);

    Optional<AppEntity> findByIdAndTenantId(String id, String tenantId);

    long countByTenantId(String tenantId);

    long countByTenantIdAndType(String tenantId, String type);
}
