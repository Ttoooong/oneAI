package com.oneai.dal.repo;

import com.oneai.dal.entity.PluginEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PluginRepository extends JpaRepository<PluginEntity, String> {

    List<PluginEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    List<PluginEntity> findByTenantIdAndIdIn(String tenantId, List<String> ids);

    PluginEntity findByIdAndTenantId(String id, String tenantId);
}
