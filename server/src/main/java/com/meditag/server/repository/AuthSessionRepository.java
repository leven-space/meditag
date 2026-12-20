package com.meditag.server.repository;

import com.meditag.server.domain.AuthSession;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface AuthSessionRepository extends JpaRepository<AuthSession, String> {
    Optional<AuthSession> findByAccessTokenHashAndRevokedAtIsNull(String accessTokenHash);
    Optional<AuthSession> findByRefreshTokenHashAndRevokedAtIsNull(String refreshTokenHash);
}
