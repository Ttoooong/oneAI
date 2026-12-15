package com.oneai.dal.repo;

import com.oneai.dal.entity.WorkflowTriggerEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkflowTriggerRepository extends JpaRepository<WorkflowTriggerEntity, String> {

    List<WorkflowTriggerEntity> findByTenantIdAndAppIdOrderByCreatedAtDesc(String tenantId, String appId);

    List<WorkflowTriggerEntity> findByEnabledTrue();

    Optional<WorkflowTriggerEntity> findByToken(String token);

    Optional<WorkflowTriggerEntity> findByIdAndTenantId(String id, String tenantId);

    void deleteByTenantIdAndAppId(String tenantId, String appId);
}
