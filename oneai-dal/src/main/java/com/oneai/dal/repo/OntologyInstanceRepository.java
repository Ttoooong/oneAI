package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyInstanceEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OntologyInstanceRepository extends JpaRepository<OntologyInstanceEntity, String> {

    List<OntologyInstanceEntity> findByTenantIdAndSpaceIdAndTypeIdOrderByUpdatedAtDesc(
            String tenantId, String spaceId, String typeId);

    List<OntologyInstanceEntity> findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(String tenantId, String spaceId);

    List<OntologyInstanceEntity> findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(String tenantId, String spaceId,
                                                                             Pageable pageable);

    Optional<OntologyInstanceEntity> findByIdAndTenantId(String id, String tenantId);

    Optional<OntologyInstanceEntity> findByTenantIdAndSpaceIdAndTypeIdAndBusinessKey(
            String tenantId, String spaceId, String typeId, String businessKey);

    List<OntologyInstanceEntity> findByTenantIdAndSpaceIdAndSearchTextContainingIgnoreCase(
            String tenantId, String spaceId, String keyword, Pageable pageable);

    long countByTenantIdAndSpaceIdAndTypeId(String tenantId, String spaceId, String typeId);

    long countByTenantIdAndSpaceId(String tenantId, String spaceId);

    void deleteByTenantIdAndSpaceIdAndTypeId(String tenantId, String spaceId, String typeId);
}
