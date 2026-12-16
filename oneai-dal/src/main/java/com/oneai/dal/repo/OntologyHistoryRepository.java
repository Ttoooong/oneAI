package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyHistoryEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OntologyHistoryRepository extends JpaRepository<OntologyHistoryEntity, String> {

    List<OntologyHistoryEntity> findByTenantIdAndSpaceIdOrderByCreatedAtDesc(
            String tenantId, String spaceId, Pageable pageable);

    List<OntologyHistoryEntity> findByTenantIdAndSpaceIdAndTargetIdOrderByCreatedAtDesc(
            String tenantId, String spaceId, String targetId);

    Optional<OntologyHistoryEntity> findByIdAndTenantId(String id, String tenantId);

    long countByTenantIdAndSpaceId(String tenantId, String spaceId);
}
