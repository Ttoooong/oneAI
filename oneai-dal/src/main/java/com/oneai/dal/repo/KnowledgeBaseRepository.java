package com.oneai.dal.repo;

import com.oneai.dal.entity.KnowledgeBaseEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KnowledgeBaseRepository extends JpaRepository<KnowledgeBaseEntity, String> {

    List<KnowledgeBaseEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<KnowledgeBaseEntity> findByIdAndTenantId(String id, String tenantId);
}
