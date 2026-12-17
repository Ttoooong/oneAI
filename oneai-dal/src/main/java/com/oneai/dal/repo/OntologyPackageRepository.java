package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyPackageEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OntologyPackageRepository extends JpaRepository<OntologyPackageEntity, String> {

    List<OntologyPackageEntity> findByTenantIdAndSpaceIdOrderByCreatedAtDesc(String tenantId, String spaceId);

    Optional<OntologyPackageEntity> findByIdAndTenantId(String id, String tenantId);

    long countByTenantIdAndSpaceId(String tenantId, String spaceId);

    void deleteByTenantIdAndSpaceId(String tenantId, String spaceId);
}
