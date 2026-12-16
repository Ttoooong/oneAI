package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyGroupEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OntologyGroupRepository extends JpaRepository<OntologyGroupEntity, String> {

    List<OntologyGroupEntity> findByTenantIdAndSpaceIdOrderBySortOrderAsc(String tenantId, String spaceId);

    Optional<OntologyGroupEntity> findByIdAndTenantId(String id, String tenantId);

    long countByTenantIdAndSpaceId(String tenantId, String spaceId);

    void deleteByTenantIdAndSpaceId(String tenantId, String spaceId);
}
