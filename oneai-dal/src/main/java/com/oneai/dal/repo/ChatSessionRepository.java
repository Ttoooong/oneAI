package com.oneai.dal.repo;

import com.oneai.dal.entity.ChatSessionEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatSessionRepository extends JpaRepository<ChatSessionEntity, String> {

    Optional<ChatSessionEntity> findByIdAndTenantIdAndUserId(String id, String tenantId, String userId);

    List<ChatSessionEntity> findByTenantIdAndUserIdOrderByUpdatedAtDesc(String tenantId, String userId);

    long countByTenantId(String tenantId);
}
