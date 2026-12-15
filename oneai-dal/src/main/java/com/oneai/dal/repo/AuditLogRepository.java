package com.oneai.dal.repo;

import com.oneai.dal.entity.AuditLogEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, String> {

    List<AuditLogEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    List<AuditLogEntity> findByTenantIdAndCreatedAtAfterOrderByCreatedAtDesc(String tenantId,
                                                                             Instant after,
                                                                             Pageable pageable);
}
