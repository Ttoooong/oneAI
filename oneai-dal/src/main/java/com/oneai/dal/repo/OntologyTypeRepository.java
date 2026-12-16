package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyTypeEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OntologyTypeRepository extends JpaRepository<OntologyTypeEntity, String> {

    List<OntologyTypeEntity> findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(String tenantId, String spaceId);

    List<OntologyTypeEntity> findByTenantIdAndSpaceIdAndKindOrderByDisplayNameAsc(
            String tenantId, String spaceId, String kind);

    List<OntologyTypeEntity> findByTenantIdAndSpaceIdAndKindInOrderByKindAscDisplayNameAsc(
            String tenantId, String spaceId, List<String> kinds);

    Optional<OntologyTypeEntity> findByIdAndTenantId(String id, String tenantId);

    Optional<OntologyTypeEntity> findByTenantIdAndSpaceIdAndApiName(String tenantId, String spaceId, String apiName);

    long countByTenantIdAndSpaceIdAndKind(String tenantId, String spaceId, String kind);

    long countByTenantIdAndSpaceId(String tenantId, String spaceId);
}
