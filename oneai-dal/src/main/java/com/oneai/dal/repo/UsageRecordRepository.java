package com.oneai.dal.repo;

import com.oneai.dal.entity.UsageRecordEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UsageRecordRepository extends JpaRepository<UsageRecordEntity, String> {

    List<UsageRecordEntity> findByTenantIdAndCreatedAtAfterOrderByCreatedAtDesc(String tenantId, Instant after);

    List<UsageRecordEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    long countByTenantIdAndCreatedAtAfter(String tenantId, Instant after);

    @Query("select coalesce(sum(u.promptTokens + u.completionTokens), 0) from UsageRecordEntity u "
            + "where u.tenantId = :tenantId and u.createdAt >= :after")
    long sumTokensSince(@Param("tenantId") String tenantId, @Param("after") Instant after);

    @Query("select u.model, count(u), coalesce(sum(u.promptTokens + u.completionTokens), 0) "
            + "from UsageRecordEntity u where u.tenantId = :tenantId and u.createdAt >= :after "
            + "group by u.model order by count(u) desc")
    List<Object[]> aggregateByModel(@Param("tenantId") String tenantId, @Param("after") Instant after);
}
