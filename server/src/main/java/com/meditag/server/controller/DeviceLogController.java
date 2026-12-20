package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.domain.DeviceLog;
import com.meditag.server.dto.DeviceLogRequest;
import com.meditag.server.service.DeviceLogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/device-logs")
@RequiredArgsConstructor
public class DeviceLogController {

    private final DeviceLogService service;

    @PostMapping
    public ResponseEntity<DeviceLog> report(@Valid @RequestBody DeviceLogRequest req) {
        return ResponseEntity.ok(service.save(req, AuthContext.familyId(), AuthContext.deviceId()));
    }

    /** 查询当前家庭日志；deviceId/level 为可选筛选。 */
    @GetMapping
    public List<DeviceLog> query(@RequestParam(required = false) String deviceId,
                                 @RequestParam(required = false) String level,
                                 @RequestParam(required = false) Long from,
                                 @RequestParam(required = false) Long to) {
        return service.query(AuthContext.familyId(), deviceId, level, from, to);
    }
}
