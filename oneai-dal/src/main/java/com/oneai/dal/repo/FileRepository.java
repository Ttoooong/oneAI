package com.oneai.dal.repo;

import com.oneai.dal.entity.FileEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FileRepository extends JpaRepository<FileEntity, String> {

    Optional<FileEntity> findByIdAndTenantId(String id, String tenantId);
}
