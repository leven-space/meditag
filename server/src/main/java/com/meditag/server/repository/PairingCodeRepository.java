package com.meditag.server.repository;

import com.meditag.server.domain.PairingCode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PairingCodeRepository extends JpaRepository<PairingCode, String> {

    /** 行锁保证同一配对码只被消费一次（并发换令牌时不会生成两台设备）。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PairingCode p where p.code = :code")
    Optional<PairingCode> findByCodeForUpdate(@Param("code") String code);
}
