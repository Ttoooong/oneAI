package com.oneai.dal.repo;

import com.oneai.dal.entity.KbTrainingJobEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 知识库训练任务仓储。
 */
public interface KbTrainingJobRepository extends JpaRepository<KbTrainingJobEntity, String> {

    List<KbTrainingJobEntity> findTop50ByTenantIdAndKbIdOrderByCreatedAtDesc(String tenantId, String kbId);
}
