package com.oneai.dal.repo;

import com.oneai.dal.entity.AccountTokenEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountTokenRepository extends JpaRepository<AccountTokenEntity, String> {

    Optional<AccountTokenEntity> findByTokenAndType(String token, String type);
}
