package com.oneai.dal.repo;

import com.oneai.dal.entity.SkillVersionEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SkillVersionRepository extends JpaRepository<SkillVersionEntity, String> {

    List<SkillVersionEntity> findByTenantIdAndSkillIdOrderByVersionDesc(String tenantId, String skillId);

    Optional<SkillVersionEntity> findFirstByTenantIdAndSkillIdOrderByVersionDesc(String tenantId,
                                                                                  String skillId);

    Optional<SkillVersionEntity> findByTenantIdAndSkillIdAndVersion(String tenantId, String skillId,
                                                                    int version);
}
