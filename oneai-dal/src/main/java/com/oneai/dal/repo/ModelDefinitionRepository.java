package com.oneai.dal.repo;

import com.oneai.dal.entity.ModelDefinitionEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModelDefinitionRepository extends JpaRepository<ModelDefinitionEntity, String> {

    List<ModelDefinitionEntity> findByTenantIdOrderByCreatedAtAsc(String tenantId);

    Optional<ModelDefinitionEntity> findByIdAndTenantId(String id, String tenantId);

    List<ModelDefinitionEntity> findByTenantIdAndProviderId(String tenantId, String providerId);

    Optional<ModelDefinitionEntity> findFirstByTenantIdAndModelKeyAndCapability(String tenantId,
                                                                                 String modelKey,
                                                                                 String capability);
}
