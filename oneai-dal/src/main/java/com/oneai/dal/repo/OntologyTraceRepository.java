package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyTraceEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 推理路径轨迹仓库。
 */
public interface OntologyTraceRepository extends JpaRepository<OntologyTraceEntity, String> {

    List<OntologyTraceEntity> findByTenantIdAndSpaceIdOrderByCreatedAtDesc(String tenantId, String spaceId,
                                                                          Pageable pageable);

    List<OntologyTraceEntity> findByTenantIdAndSpaceIdOrderByCreatedAtAsc(String tenantId, String spaceId,
                                                                         Pageable pageable);

    long countByTenantIdAndSpaceId(String tenantId, String spaceId);

    long countByTenantIdAndSpaceIdAndUsefulIsNotNull(String tenantId, String spaceId);

    long countByTenantIdAndSpaceIdAndUseful(String tenantId, String spaceId, Boolean useful);

    /** 把轨迹挂到助手消息上，便于从回答回看依据。 */
    @Modifying
    @Query("update OntologyTraceEntity t set t.messageId = :messageId, t.sessionId = :sessionId "
            + "where t.id = :id and t.tenantId = :tenantId")
    int attachMessage(@Param("tenantId") String tenantId,
                      @Param("id") String id,
                      @Param("sessionId") String sessionId,
                      @Param("messageId") String messageId);

    Optional<OntologyTraceEntity> findByIdAndTenantId(String id, String tenantId);

    void deleteByTenantIdAndSpaceId(String tenantId, String spaceId);
}
