package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyTraceEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 推理路径轨迹仓库。
 */
public interface OntologyTraceRepository extends JpaRepository<OntologyTraceEntity, String> {

    List<OntologyTraceEntity> findByTenantIdAndSpaceIdOrderByCreatedAtDesc(String tenantId, String spaceId,
                                                                          Pageable pageable);

    List<OntologyTraceEntity> findByTenantIdAndSpaceIdOrderByCreatedAtAsc(String tenantId, String spaceId,
                                                                         Pageable pageable);

    long countByTenantIdAndSpaceId(String tenantId, String spaceId);

    Optional<OntologyTraceEntity> findByIdAndTenantId(String id, String tenantId);

    void deleteByTenantIdAndSpaceId(String tenantId, String spaceId);
}
