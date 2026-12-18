package com.oneai.dal.repo;

import com.oneai.dal.entity.SkillEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SkillRepository extends JpaRepository<SkillEntity, String> {

    List<SkillEntity> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<SkillEntity> findByIdAndTenantId(String id, String tenantId);

    List<SkillEntity> findByTenantIdAndIdIn(String tenantId, List<String> ids);

    long countByTenantId(String tenantId);

    /**
     * 原子地递增使用次数。
     *
     * <p>原先是在内存里 {@code usageCount + 1} 再整体保存，并发调用会互相覆盖，
     * 计数永久偏低。数据库侧自增可以避免这个问题。
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SkillEntity s set s.usageCount = s.usageCount + 1, s.updatedAt = :now where s.id = :id")
    int incrementUsageCount(@Param("id") String id, @Param("now") Instant now);
}
