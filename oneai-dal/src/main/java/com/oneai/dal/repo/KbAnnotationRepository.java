package com.oneai.dal.repo;

import com.oneai.dal.entity.KbAnnotationEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbAnnotationRepository extends JpaRepository<KbAnnotationEntity, String> {

    List<KbAnnotationEntity> findByTenantIdAndKbIdOrderByCreatedAtDesc(String tenantId, String kbId);
}
