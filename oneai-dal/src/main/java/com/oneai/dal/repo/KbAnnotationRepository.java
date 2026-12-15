package com.oneai.dal.repo;

import com.oneai.dal.entity.KbAnnotationEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbAnnotationRepository extends JpaRepository<KbAnnotationEntity, String> {

    List<KbAnnotationEntity> findTop100ByTenantIdAndKbIdOrderByCreatedAtDesc(String tenantId, String kbId);

    KbAnnotationEntity findByIdAndTenantId(String id, String tenantId);
}
