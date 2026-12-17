package com.oneai.dal.repo;

import com.oneai.dal.entity.OntologyInstanceEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OntologyInstanceRepository extends JpaRepository<OntologyInstanceEntity, String> {

    List<OntologyInstanceEntity> findByTenantIdAndSpaceIdAndTypeIdOrderByUpdatedAtDesc(
            String tenantId, String spaceId, String typeId);

    List<OntologyInstanceEntity> findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(String tenantId, String spaceId);

    List<OntologyInstanceEntity> findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(String tenantId, String spaceId,
                                                                             Pageable pageable);

    Page<OntologyInstanceEntity> findByTenantIdAndSpaceId(String tenantId, String spaceId, Pageable pageable);

    Page<OntologyInstanceEntity> findByTenantIdAndSpaceIdAndTypeId(String tenantId, String spaceId, String typeId,
                                                                  Pageable pageable);

    Page<OntologyInstanceEntity> findByTenantIdAndSpaceIdAndSearchTextContainingIgnoreCase(
            String tenantId, String spaceId, String keyword, Pageable pageable);

    Page<OntologyInstanceEntity> findByTenantIdAndSpaceIdAndTypeIdAndSearchTextContainingIgnoreCase(
            String tenantId, String spaceId, String typeId, String keyword, Pageable pageable);

    /**
     * MySQL 全文检索（需先按 scripts/ontology-fulltext.sql 建立 ngram 索引）。
     * 索引未就绪时调用方会捕获异常并回退到 LIKE。
     */
    @Query(value = "select * from oneai_ontology_instance "
            + "where tenant_id = :tenantId and space_id = :spaceId "
            + "and match(search_text) against(:keyword in boolean mode)",
            nativeQuery = true)
    List<OntologyInstanceEntity> searchFullText(@Param("tenantId") String tenantId,
                                                @Param("spaceId") String spaceId,
                                                @Param("keyword") String keyword,
                                                Pageable pageable);

    Optional<OntologyInstanceEntity> findByIdAndTenantId(String id, String tenantId);

    Optional<OntologyInstanceEntity> findByTenantIdAndSpaceIdAndTypeIdAndBusinessKey(
            String tenantId, String spaceId, String typeId, String businessKey);

    long countByTenantIdAndSpaceIdAndTypeId(String tenantId, String spaceId, String typeId);

    long countByTenantIdAndSpaceId(String tenantId, String spaceId);

    void deleteByTenantIdAndSpaceIdAndTypeId(String tenantId, String spaceId, String typeId);
}
