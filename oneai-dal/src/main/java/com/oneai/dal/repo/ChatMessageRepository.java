package com.oneai.dal.repo;

import com.oneai.dal.entity.ChatMessageEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessageEntity, String> {

    List<ChatMessageEntity> findByTenantIdAndSessionIdOrderByCreatedAtAsc(String tenantId, String sessionId);
}
