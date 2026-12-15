package com.oneai.dal.repo;

import com.oneai.dal.entity.AgentRunEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentRunRepository extends JpaRepository<AgentRunEntity, String> {

    List<AgentRunEntity> findByTenantIdAndAppIdOrderByCreatedAtDesc(String tenantId, String appId);

    List<AgentRunEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<AgentRunEntity> findByTenantIdAndId(String tenantId, String id);
}
