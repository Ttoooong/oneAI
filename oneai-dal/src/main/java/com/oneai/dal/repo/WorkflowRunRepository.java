package com.oneai.dal.repo;

import com.oneai.dal.entity.WorkflowRunEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkflowRunRepository extends JpaRepository<WorkflowRunEntity, String> {

    List<WorkflowRunEntity> findTop20ByTenantIdAndAppIdOrderByStartedAtDesc(String tenantId, String appId);

    long countByTenantId(String tenantId);

    long countByTenantIdAndStatus(String tenantId, String status);
}
