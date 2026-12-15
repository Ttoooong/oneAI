package com.oneai.dal.repo;

import com.oneai.dal.entity.WorkflowVersionEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 工作流版本仓储。
 */
public interface WorkflowVersionRepository extends JpaRepository<WorkflowVersionEntity, String> {

    List<WorkflowVersionEntity> findByTenantIdAndAppIdOrderByVersionDesc(String tenantId, String appId);

    Optional<WorkflowVersionEntity> findFirstByTenantIdAndAppIdOrderByVersionDesc(String tenantId, String appId);

    Optional<WorkflowVersionEntity> findByIdAndTenantIdAndAppId(String id, String tenantId, String appId);
}
