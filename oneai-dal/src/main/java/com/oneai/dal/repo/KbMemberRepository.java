package com.oneai.dal.repo;

import com.oneai.dal.entity.KbMemberEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbMemberRepository extends JpaRepository<KbMemberEntity, String> {

    List<KbMemberEntity> findByTenantIdAndKbIdOrderByCreatedAtAsc(String tenantId, String kbId);

    Optional<KbMemberEntity> findByIdAndTenantId(String id, String tenantId);

    Optional<KbMemberEntity> findByTenantIdAndKbIdAndUserId(String tenantId, String kbId, String userId);
}
