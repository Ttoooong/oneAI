package com.oneai.dal.repo;

import com.oneai.dal.entity.SkillEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SkillRepository extends JpaRepository<SkillEntity, String> {

    List<SkillEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<SkillEntity> findByIdAndTenantId(String id, String tenantId);

    List<SkillEntity> findByTenantIdAndIdIn(String tenantId, List<String> ids);

    long countByTenantId(String tenantId);
}
