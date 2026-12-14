package com.oneai.dal.repo;

import com.oneai.dal.entity.McpServerEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface McpServerRepository extends JpaRepository<McpServerEntity, String> {

    List<McpServerEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<McpServerEntity> findByIdAndTenantId(String id, String tenantId);

    long countByTenantId(String tenantId);
}
