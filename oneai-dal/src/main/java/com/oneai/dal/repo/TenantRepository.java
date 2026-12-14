package com.oneai.dal.repo;

import com.oneai.dal.entity.TenantEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantRepository extends JpaRepository<TenantEntity, String> {

    Optional<TenantEntity> findBySlug(String slug);

    boolean existsBySlug(String slug);
}
