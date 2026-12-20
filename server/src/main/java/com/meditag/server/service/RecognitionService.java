package com.meditag.server.service;

import com.meditag.server.domain.RecognitionLog;
import com.meditag.server.dto.RecognitionRequest;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.RecognitionLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class RecognitionService {

    private final RecognitionLogRepository repository;
    private final MedicineRepository medicineRepository;

    /** 设备/用户上报识别记录；家庭与 deviceId 由认证上下文注入，不信任客户端。 */
    public RecognitionLog save(RecognitionRequest req, String familyId, String principalDeviceId) {
        medicineRepository.findById(req.medicineId())
                .filter(m -> familyId.equals(m.getFamilyId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                        "药品批次不存在: " + req.medicineId()));
        String deviceId = principalDeviceId != null ? principalDeviceId : req.deviceId();
        return repository.save(RecognitionLog.builder()
                .id(req.id())
                .familyId(familyId)
                .medicineId(req.medicineId())
                .packId(req.packId())
                .nfcUid(req.nfcUid())
                .recognitionMode(req.recognitionMode() != null ? req.recognitionMode() : "nfc")
                .confidence(req.confidence())
                .resultStatus(req.resultStatus())
                .deviceId(deviceId)
                .timestamp(req.timestampEpoch() != null
                        ? Instant.ofEpochSecond(req.timestampEpoch())
                        : Instant.now())
                .build());
    }
}
