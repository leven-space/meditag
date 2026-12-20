package com.meditag.server.service;

import com.meditag.server.auth.TokenCodec;
import com.meditag.server.domain.Device;
import com.meditag.server.domain.Family;
import com.meditag.server.dto.DeviceView;
import com.meditag.server.dto.PairDeviceRequest;
import com.meditag.server.dto.PairDeviceResponse;
import com.meditag.server.dto.PairingCodeResponse;
import com.meditag.server.repository.DeviceRepository;
import com.meditag.server.repository.FamilyRepository;
import com.meditag.server.repository.PairingCodeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 设备配对：配对码换令牌、令牌哈希落库、吊销后失效、家庭隔离列表。 */
@SpringBootTest
class DeviceServiceTest {

    @Autowired
    private DeviceService deviceService;
    @Autowired
    private DeviceRepository deviceRepository;
    @Autowired
    private PairingCodeRepository pairingCodeRepository;
    @Autowired
    private FamilyRepository familyRepository;

    @BeforeEach
    void clean() {
        deviceRepository.deleteAll();
        pairingCodeRepository.deleteAll();
        familyRepository.deleteAll();
        familyRepository.save(Family.builder()
                .id("fam-1").name("我的家").createdAt(Instant.now()).build());
        familyRepository.save(Family.builder()
                .id("fam-2").name("父母家").createdAt(Instant.now()).build());
    }

    @Test
    void pair_returns_token_once_and_stores_only_hash() {
        PairingCodeResponse code = deviceService.createPairingCode("fam-1", "u1");

        PairDeviceResponse paired = deviceService.pair(
                new PairDeviceRequest(code.code(), "客厅手机", "Redmi Note 14 Pro"), "ip-1");

        assertEquals("fam-1", paired.familyId());
        assertNotNull(paired.deviceToken());
        Device device = deviceRepository.findById(paired.deviceId()).orElseThrow();
        assertEquals("active", device.getStatus());
        assertEquals(TokenCodec.sha256(paired.deviceToken()), device.getTokenHash());
        assertNotEquals(paired.deviceToken(), device.getTokenHash());
    }

    @Test
    void pair_rejects_used_code() {
        PairingCodeResponse code = deviceService.createPairingCode("fam-1", "u1");
        deviceService.pair(new PairDeviceRequest(code.code(), "手机", null), "ip-1");

        ApiExceptionAssert.assertCode("PAIRING_CODE_INVALID", () ->
                deviceService.pair(new PairDeviceRequest(code.code(), "另一台", null), "ip-1"));
    }

    @Test
    void list_only_returns_current_family_devices() {
        PairDeviceResponse d1 = deviceService.pair(new PairDeviceRequest(
                deviceService.createPairingCode("fam-1", "u1").code(), "家一设备", null), "ip-1");
        deviceService.pair(new PairDeviceRequest(
                deviceService.createPairingCode("fam-2", "u2").code(), "家二设备", null), "ip-2");

        List<DeviceView> list = deviceService.list("fam-1");

        assertEquals(1, list.size());
        assertEquals(d1.deviceId(), list.get(0).id());
    }

    @Test
    void revoke_invalidates_token_and_hides_from_active_lookup() {
        PairDeviceResponse paired = deviceService.pair(new PairDeviceRequest(
                deviceService.createPairingCode("fam-1", "u1").code(), "手机", null), "ip-1");

        deviceService.revoke("fam-1", paired.deviceId());

        assertTrue(deviceRepository.findByTokenHashAndStatus(
                TokenCodec.sha256(paired.deviceToken()), "active").isEmpty());
        assertEquals("revoked", deviceRepository.findById(paired.deviceId())
                .orElseThrow().getStatus());
    }

    @Test
    void rename_rejects_device_from_another_family() {
        PairDeviceResponse paired = deviceService.pair(new PairDeviceRequest(
                deviceService.createPairingCode("fam-2", "u2").code(), "手机", null), "ip-2");

        ApiExceptionAssert.assertStatus(org.springframework.http.HttpStatus.NOT_FOUND, () ->
                deviceService.rename("fam-1", paired.deviceId(), "改名"));
    }

    @Test
    void pair_rate_limits_repeated_failures() {
        for (int i = 0; i < 8; i++) {
            ApiExceptionAssert.assertCode("PAIRING_CODE_INVALID", () ->
                    deviceService.pair(new PairDeviceRequest("000000", "手机", null), "ip-limit"));
        }
        ApiExceptionAssert.assertStatus(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, () ->
                deviceService.pair(new PairDeviceRequest("000000", "手机", null), "ip-limit"));
    }
}
