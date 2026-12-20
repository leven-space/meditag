package com.meditag.server.service;

import com.meditag.server.auth.PairingAttemptLimiter;
import com.meditag.server.auth.TokenCodec;
import com.meditag.server.domain.Device;
import com.meditag.server.domain.PairingCode;
import com.meditag.server.dto.*;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.DeviceRepository;
import com.meditag.server.repository.FamilyRepository;
import com.meditag.server.repository.PairingCodeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 设备配对：网页生成 6 位码 → 设备换长期令牌；支持改名、吊销/解绑。 */
@Service
@RequiredArgsConstructor
public class DeviceService {

    private static final Duration PAIRING_TTL = Duration.ofMinutes(10);

    private final DeviceRepository deviceRepository;
    private final PairingCodeRepository pairingCodeRepository;
    private final FamilyRepository familyRepository;
    private final PairingAttemptLimiter attemptLimiter;
    private final Clock clock;

    @Transactional
    public PairingCodeResponse createPairingCode(String familyId, String userId) {
        Instant now = clock.instant();
        PairingCode code = null;
        for (int i = 0; i < 20; i++) {
            String candidate = TokenCodec.newNumericCode();
            PairingCode existing = pairingCodeRepository.findById(candidate).orElse(null);
            boolean reusable = existing == null
                    || existing.getUsedAt() != null
                    || existing.getExpiresAt() == null
                    || existing.getExpiresAt().isBefore(now);
            if (reusable) {
                code = PairingCode.builder()
                        .code(candidate)
                        .familyId(familyId)
                        .createdByUserId(userId)
                        .expiresAt(now.plus(PAIRING_TTL))
                        .build();
                break;
            }
        }
        if (code == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PAIRING_CODE_UNAVAILABLE",
                    "配对码生成失败，请稍后重试");
        }
        pairingCodeRepository.save(code);
        return new PairingCodeResponse(code.getCode(), code.getExpiresAt());
    }

    @Transactional
    public PairDeviceResponse pair(PairDeviceRequest req, String clientKey) {
        attemptLimiter.check(clientKey);
        Instant now = clock.instant();
        PairingCode code = pairingCodeRepository.findByCodeForUpdate(req.code())
                .orElseThrow(() -> invalidCode(clientKey));
        if (code.getUsedAt() != null || code.getExpiresAt() == null
                || code.getExpiresAt().isBefore(now)) {
            throw invalidCode(clientKey);
        }
        if (!familyRepository.existsById(code.getFamilyId())) {
            throw invalidCode(clientKey);
        }

        String token = TokenCodec.newToken();
        String name = (req.name() == null || req.name().isBlank())
                ? "未命名设备" : req.name().trim();
        Device device = deviceRepository.save(Device.builder()
                .id(UUID.randomUUID().toString())
                .familyId(code.getFamilyId())
                .name(name)
                .model(req.model())
                .tokenHash(TokenCodec.sha256(token))
                .status("active")
                .pairedAt(now)
                .lastSeenAt(now)
                .build());

        code.setUsedAt(now);
        pairingCodeRepository.save(code);
        attemptLimiter.reset(clientKey);
        return new PairDeviceResponse(device.getId(), token, device.getFamilyId(), device.getName());
    }

    @Transactional(readOnly = true)
    public List<DeviceView> list(String familyId) {
        return deviceRepository.findByFamilyIdOrderByPairedAtDesc(familyId).stream()
                .map(DeviceView::of)
                .toList();
    }

    @Transactional
    public DeviceView rename(String familyId, String deviceId, String name) {
        Device device = deviceRepository.findByIdAndFamilyId(deviceId, familyId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "设备不存在"));
        device.setName(name.trim());
        return DeviceView.of(deviceRepository.save(device));
    }

    /** 吊销并解绑：令牌置空、状态 revoked，设备下次请求 401。 */
    @Transactional
    public void revoke(String familyId, String deviceId) {
        Device device = deviceRepository.findByIdAndFamilyId(deviceId, familyId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "设备不存在"));
        device.setStatus("revoked");
        device.setTokenHash(null);
        deviceRepository.save(device);
    }

    private ApiException invalidCode(String clientKey) {
        attemptLimiter.recordFailure(clientKey);
        return new ApiException(HttpStatus.BAD_REQUEST, "PAIRING_CODE_INVALID",
                "配对码无效或已过期，请让家人重新生成");
    }
}
