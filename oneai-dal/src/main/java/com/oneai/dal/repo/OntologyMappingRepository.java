package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyMappingEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OntologyMappingRepository extends JpaRepository<OntologyMappingEntity, String> {

    List<OntologyMappingEntity> findByTenantIdAndSpaceIdOrderByCreatedAtDesc(String tenantId, String spaceId);

    Optional<OntologyMappingEntity> findByIdAndTenantId(String id, String tenantId);

    long countByTenantIdAndSpaceId(String tenantId, String spaceId);

    void deleteByTenantIdAndSpaceId(String tenantId, String spaceId);
}
