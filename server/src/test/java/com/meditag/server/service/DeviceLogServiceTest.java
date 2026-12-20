package com.meditag.server.service;

import com.meditag.server.domain.DeviceLog;
import com.meditag.server.dto.DeviceLogRequest;
import com.meditag.server.repository.DeviceLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 设备日志：家庭隔离、级别/设备筛选（修复 null 组合查询）、设备身份覆盖 deviceId。 */
@SpringBootTest
class DeviceLogServiceTest {

    @Autowired
    private DeviceLogService service;
    @Autowired
    private DeviceLogRepository repository;

    @BeforeEach
    void clean() {
        repository.deleteAll();
        service.save(new DeviceLogRequest("l1", "dev-1", "INFO", "READ_NFC", "读标签", null),
                "fam-1", null);
        service.save(new DeviceLogRequest("l2", "dev-2", "WARN", "READ_NFC", "读标签失败", null),
                "fam-1", null);
        service.save(new DeviceLogRequest("l3", "dev-1", "ERROR", "SYNC", "同步失败", null),
                "fam-2", null);
    }

    @Test
    void query_returns_only_current_family() {
        List<DeviceLog> logs = service.query("fam-1", null, null, null, null);

        assertEquals(2, logs.size());
        assertTrue(logs.stream().allMatch(l -> "fam-1".equals(l.getFamilyId())));
    }

    @Test
    void query_filters_by_level_without_dropping_rows() {
        List<DeviceLog> logs = service.query("fam-1", null, "WARN", null, null);

        assertEquals(1, logs.size());
        assertEquals("l2", logs.get(0).getId());
    }

    @Test
    void query_filters_by_device_and_level_together() {
        assertTrue(service.query("fam-1", "dev-1", "WARN", null, null).isEmpty());
        assertEquals(1, service.query("fam-1", "dev-1", "INFO", null, null).size());
    }

    @Test
    void device_principal_overrides_client_device_id() {
        DeviceLog saved = service.save(
                new DeviceLogRequest("l4", "spoofed-device", "INFO", "READ_NFC", "读标签", null),
                "fam-1", "device-1");

        assertEquals("device-1", saved.getDeviceId());
        assertEquals("fam-1", saved.getFamilyId());
    }
}
