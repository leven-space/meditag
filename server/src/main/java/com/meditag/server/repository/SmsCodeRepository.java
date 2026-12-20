package com.meditag.server.repository;

import com.meditag.server.domain.SmsCode;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SmsCodeRepository extends JpaRepository<SmsCode, String> {
    Optional<SmsCode> findFirstByPhoneAndSceneOrderByCreatedAtDesc(String phone, String scene);
    Optional<SmsCode> findFirstByPhoneAndSceneAndUsedAtIsNullOrderByCreatedAtDesc(
            String phone, String scene);
}
