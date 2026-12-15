package com.oneai.dal.repo;

import com.oneai.dal.entity.GraphNodeEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GraphNodeRepository extends JpaRepository<GraphNodeEntity, String> {

    List<GraphNodeEntity> findByTenantIdAndKbIdOrderByCreatedAtAsc(String tenantId, String kbId);

    Optional<GraphNodeEntity> findFirstByTenantIdAndKbIdAndName(String tenantId, String kbId, String name);

    List<GraphNodeEntity> findByTenantIdAndKbIdAndNameIn(String tenantId, String kbId,
                                                         Collection<String> names);

    List<GraphNodeEntity> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);

    long countByTenantIdAndKbId(String tenantId, String kbId);

    void deleteByTenantIdAndKbId(String tenantId, String kbId);
}
