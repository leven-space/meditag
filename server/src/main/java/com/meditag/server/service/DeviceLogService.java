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

    public DeviceLog save(DeviceLogRequest req, String familyId, String principalDeviceId) {
        return repository.save(DeviceLog.builder()
                .id(req.id())
                .familyId(familyId)
                .deviceId(principalDeviceId != null ? principalDeviceId : req.deviceId())
                .level(req.level())
                .event(req.event())
                .message(req.message())
                .timestamp(req.timestampEpoch() != null
                        ? Instant.ofEpochSecond(req.timestampEpoch())
                        : Instant.now())
                .build());
    }

    public List<DeviceLog> query(String familyId, String deviceId, String level, Long from, Long to) {
        Instant f = from != null ? Instant.ofEpochSecond(from) : Instant.EPOCH;
        Instant t = to != null ? Instant.ofEpochSecond(to) : Instant.now().plusSeconds(60);
        return repository.search(familyId, blankToNull(deviceId), blankToNull(level), f, t);
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }
}
