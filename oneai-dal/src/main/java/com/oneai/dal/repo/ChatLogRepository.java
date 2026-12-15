package com.oneai.dal.repo;

import com.oneai.dal.entity.ChatLogEntity;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 对话日志仓储。
 */
public interface ChatLogRepository extends JpaRepository<ChatLogEntity, String> {

    @Query("""
            select log from ChatLogEntity log
            where log.tenantId = :tenantId
              and (:appId is null or log.appId = :appId)
              and (:feedback is null or log.feedback = :feedback)
            order by log.createdAt desc
            """)
    List<ChatLogEntity> search(@Param("tenantId") String tenantId,
                               @Param("appId") String appId,
                               @Param("feedback") Integer feedback,
                               Pageable pageable);

    long countByTenantIdAndAppId(String tenantId, String appId);

    long countByTenantIdAndAppIdAndFeedback(String tenantId, String appId, int feedback);

    long countByTenantIdAndFeedback(String tenantId, int feedback);

    long countByTenantId(String tenantId);
}
