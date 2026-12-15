package com.oneai.dal.repo;

import com.oneai.dal.entity.TenantQuotaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantQuotaRepository extends JpaRepository<TenantQuotaEntity, String> {
}
