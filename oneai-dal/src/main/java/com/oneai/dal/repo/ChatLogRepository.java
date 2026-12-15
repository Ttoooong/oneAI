package com.oneai.dal.repo;

import com.oneai.dal.entity.ChatLogEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatLogRepository extends JpaRepository<ChatLogEntity, String> {

    List<ChatLogEntity> findTop50ByTenantIdAndAppIdOrderByCreatedAtDesc(String tenantId, String appId);

    ChatLogEntity findByIdAndTenantId(String id, String tenantId);

    long countByTenantId(String tenantId);
}
