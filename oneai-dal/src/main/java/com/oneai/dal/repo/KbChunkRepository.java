package com.oneai.dal.repo;

import com.oneai.dal.entity.KbChunkEntity;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbChunkRepository extends JpaRepository<KbChunkEntity, String> {

    List<KbChunkEntity> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);

    List<KbChunkEntity> findByTenantIdAndKbIdOrderBySeqAsc(String tenantId, String kbId);

    List<KbChunkEntity> findByTenantIdAndDocumentIdOrderBySeqAsc(String tenantId, String documentId);

    long countByTenantIdAndKbId(String tenantId, String kbId);

    long countByTenantId(String tenantId);

    void deleteByTenantIdAndDocumentId(String tenantId, String documentId);
}
