package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologySpaceEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OntologySpaceRepository extends JpaRepository<OntologySpaceEntity, String> {

    List<OntologySpaceEntity> findByTenantIdOrderByCreatedAtAsc(String tenantId);

    Optional<OntologySpaceEntity> findByIdAndTenantId(String id, String tenantId);

    Optional<OntologySpaceEntity> findByTenantIdAndSpaceKey(String tenantId, String spaceKey);

    long countByTenantId(String tenantId);
}
