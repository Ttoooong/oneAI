package com.oneai.dal.repo;

import com.oneai.dal.entity.GraphEdgeEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GraphEdgeRepository extends JpaRepository<GraphEdgeEntity, String> {

    List<GraphEdgeEntity> findByTenantIdAndKbIdOrderByCreatedAtAsc(String tenantId, String kbId);

    List<GraphEdgeEntity> findByTenantIdAndKbIdAndSourceIdIn(String tenantId, String kbId,
                                                              Collection<String> sourceIds);

    List<GraphEdgeEntity> findByTenantIdAndKbIdAndTargetIdIn(String tenantId, String kbId,
                                                              Collection<String> targetIds);

    Optional<GraphEdgeEntity> findFirstByTenantIdAndKbIdAndSourceIdAndTargetIdAndType(
            String tenantId, String kbId, String sourceId, String targetId, String type);

    long countByTenantIdAndKbId(String tenantId, String kbId);

    void deleteByTenantIdAndKbId(String tenantId, String kbId);
}
