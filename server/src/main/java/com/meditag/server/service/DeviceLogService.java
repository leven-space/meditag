package com.meditag.server.service;

import com.meditag.server.domain.DeviceLog;
import com.meditag.server.dto.DeviceLogRequest;
import com.meditag.server.repository.DeviceLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DeviceLogService {

    private final DeviceLogRepository repository;

    public DeviceLog save(DeviceLogRequest req) {
        return repository.save(DeviceLog.builder()
                .id(req.id())
                .deviceId(req.deviceId())
                .level(req.level())
                .event(req.event())
                .message(req.message())
                .timestamp(req.timestampEpoch() != null
                        ? Instant.ofEpochSecond(req.timestampEpoch())
                        : Instant.now())
                .build());
    }

    public List<DeviceLog> query(String deviceId, String level, Long from, Long to) {
        Instant f = from != null ? Instant.ofEpochSecond(from) : Instant.EPOCH;
        Instant t = to != null ? Instant.ofEpochSecond(to) : Instant.now().plusSeconds(60);
        if (deviceId != null || level != null || from != null || to != null) {
            return repository.findByDeviceIdAndLevelAndTimestampBetween(
                    deviceId, level, f, t);
        }
        return repository.findAll();
    }
}
