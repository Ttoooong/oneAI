package com.oneai.dal.repo;

import com.oneai.dal.entity.KbWebSourceEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbWebSourceRepository extends JpaRepository<KbWebSourceEntity, String> {

    List<KbWebSourceEntity> findByTenantIdAndKbIdOrderByCreatedAtDesc(String tenantId, String kbId);

    List<KbWebSourceEntity> findByEnabledTrue();

    KbWebSourceEntity findByIdAndTenantId(String id, String tenantId);
}
