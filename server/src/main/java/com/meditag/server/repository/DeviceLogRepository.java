package com.meditag.server.repository;

import com.meditag.server.domain.DeviceLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;

public interface DeviceLogRepository extends JpaRepository<DeviceLog, String> {
    List<DeviceLog> findByDeviceIdAndLevelAndTimestampBetween(
            String deviceId, String level, Instant from, Instant to);
}
