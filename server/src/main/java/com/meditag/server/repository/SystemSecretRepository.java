package com.meditag.server.repository;

import com.meditag.server.domain.SystemSecret;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SystemSecretRepository extends JpaRepository<SystemSecret, String> {
}
