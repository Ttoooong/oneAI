package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyIssueEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OntologyIssueRepository extends JpaRepository<OntologyIssueEntity, String> {

    List<OntologyIssueEntity> findByTenantIdAndSpaceIdAndKindOrderBySeverityAscCreatedAtDesc(
            String tenantId, String spaceId, String kind);

    List<OntologyIssueEntity> findByTenantIdAndSpaceIdAndStatusOrderByCreatedAtDesc(
            String tenantId, String spaceId, String status);

    Optional<OntologyIssueEntity> findByIdAndTenantId(String id, String tenantId);

    long countByTenantIdAndSpaceIdAndKindAndStatus(String tenantId, String spaceId, String kind, String status);

    long countByTenantIdAndSpaceIdAndKind(String tenantId, String spaceId, String kind);

    void deleteByTenantIdAndSpaceIdAndKind(String tenantId, String spaceId, String kind);

    void deleteByTenantIdAndSpaceId(String tenantId, String spaceId);
}
