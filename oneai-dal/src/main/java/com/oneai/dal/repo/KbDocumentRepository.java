package com.oneai.dal.repo;

import com.oneai.dal.entity.KbDocumentEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbDocumentRepository extends JpaRepository<KbDocumentEntity, String> {

    List<KbDocumentEntity> findByTenantIdAndKbIdOrderByCreatedAtDesc(String tenantId, String kbId);

    Optional<KbDocumentEntity> findByIdAndTenantId(String id, String tenantId);

    long countByTenantIdAndKbId(String tenantId, String kbId);

    long countByTenantId(String tenantId);
}
