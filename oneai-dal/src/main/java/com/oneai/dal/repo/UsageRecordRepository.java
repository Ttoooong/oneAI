package com.oneai.dal.repo;

import com.oneai.dal.entity.UsageRecordEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UsageRecordRepository extends JpaRepository<UsageRecordEntity, String> {

    List<UsageRecordEntity> findByTenantIdAndCreatedAtAfterOrderByCreatedAtDesc(String tenantId, Instant after);

    List<UsageRecordEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId);
}
