package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyEdgeEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 关系实例仓储。
 *
 * <p>{@code spaceId} 与 {@code fromId}/{@code toId} 直接相连时 Spring Data 会把
 * {@code SpaceIdFromId} 误解析成嵌套属性，因此涉及这两个字段的查询全部用显式 JPQL。</p>
 */
public interface OntologyEdgeRepository extends JpaRepository<OntologyEdgeEntity, String> {

    List<OntologyEdgeEntity> findByTenantIdAndSpaceId(String tenantId, String spaceId);

    Page<OntologyEdgeEntity> findByTenantIdAndSpaceId(String tenantId, String spaceId, Pageable pageable);

    Optional<OntologyEdgeEntity> findFirstByTenantIdAndSpaceIdAndRelationTypeIdAndFromIdAndToId(
            String tenantId, String spaceId, String relationTypeId, String fromId, String toId);

    /** 与某个实例相连的所有关系（出边 + 入边），用于实例详情分页。 */
    @Query(value = "select e from OntologyEdgeEntity e "
            + "where e.tenantId = :tenantId and e.spaceId = :spaceId "
            + "and (e.fromId = :instanceId or e.toId = :instanceId)",
            countQuery = "select count(e) from OntologyEdgeEntity e "
                    + "where e.tenantId = :tenantId and e.spaceId = :spaceId "
                    + "and (e.fromId = :instanceId or e.toId = :instanceId)")
    Page<OntologyEdgeEntity> pageByInstance(@Param("tenantId") String tenantId,
                                            @Param("spaceId") String spaceId,
                                            @Param("instanceId") String instanceId,
                                            Pageable pageable);

    Optional<OntologyEdgeEntity> findByIdAndTenantId(String id, String tenantId);

    long countByTenantIdAndSpaceId(String tenantId, String spaceId);

    long countByTenantIdAndSpaceIdAndRelationTypeId(String tenantId, String spaceId, String relationTypeId);

    @Query("select e from OntologyEdgeEntity e "
            + "where e.tenantId = :tenantId and e.spaceId = :spaceId and e.fromId = :fromId")
    List<OntologyEdgeEntity> findByFromId(@Param("tenantId") String tenantId,
                                          @Param("spaceId") String spaceId,
                                          @Param("fromId") String fromId);

    @Query("select e from OntologyEdgeEntity e "
            + "where e.tenantId = :tenantId and e.spaceId = :spaceId and e.toId = :toId")
    List<OntologyEdgeEntity> findByToId(@Param("tenantId") String tenantId,
                                        @Param("spaceId") String spaceId,
                                        @Param("toId") String toId);

    @Query("select e from OntologyEdgeEntity e "
            + "where e.tenantId = :tenantId and e.spaceId = :spaceId and e.fromId in :fromIds")
    List<OntologyEdgeEntity> findByFromIdIn(@Param("tenantId") String tenantId,
                                            @Param("spaceId") String spaceId,
                                            @Param("fromIds") Collection<String> fromIds);

    @Query("select e from OntologyEdgeEntity e "
            + "where e.tenantId = :tenantId and e.spaceId = :spaceId and e.toId in :toIds")
    List<OntologyEdgeEntity> findByToIdIn(@Param("tenantId") String tenantId,
                                          @Param("spaceId") String spaceId,
                                          @Param("toIds") Collection<String> toIds);

    @Modifying
    @Query("delete from OntologyEdgeEntity e "
            + "where e.tenantId = :tenantId and e.spaceId = :spaceId and e.fromId = :fromId")
    void deleteByFromId(@Param("tenantId") String tenantId,
                        @Param("spaceId") String spaceId,
                        @Param("fromId") String fromId);

    @Modifying
    @Query("delete from OntologyEdgeEntity e "
            + "where e.tenantId = :tenantId and e.spaceId = :spaceId and e.toId = :toId")
    void deleteByToId(@Param("tenantId") String tenantId,
                      @Param("spaceId") String spaceId,
                      @Param("toId") String toId);

    @Modifying
    @Query("delete from OntologyEdgeEntity e "
            + "where e.tenantId = :tenantId and e.spaceId = :spaceId and e.relationTypeId = :relationTypeId")
    void deleteByRelationTypeId(@Param("tenantId") String tenantId,
                                @Param("spaceId") String spaceId,
                                @Param("relationTypeId") String relationTypeId);
}
