package com.meditag.server.repository;

import com.meditag.server.domain.RecognitionLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecognitionLogRepository extends JpaRepository<RecognitionLog, String> {
}
