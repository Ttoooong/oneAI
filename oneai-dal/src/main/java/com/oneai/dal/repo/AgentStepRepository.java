package com.oneai.dal.repo;

import com.oneai.dal.entity.AgentStepEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentStepRepository extends JpaRepository<AgentStepEntity, String> {

    List<AgentStepEntity> findByTenantIdAndRunIdOrderBySeqAsc(String tenantId, String runId);
}
