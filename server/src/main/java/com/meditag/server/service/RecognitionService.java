package com.meditag.server.service;

import com.meditag.server.domain.RecognitionLog;
import com.meditag.server.dto.RecognitionRequest;
import com.meditag.server.repository.RecognitionLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class RecognitionService {

    private final RecognitionLogRepository repository;

    public RecognitionLog save(RecognitionRequest req) {
        return repository.save(RecognitionLog.builder()
                .id(req.id())
                .medicineId(req.medicineId())
                .packId(req.packId())
                .nfcUid(req.nfcUid())
                .recognitionMode(req.recognitionMode() != null ? req.recognitionMode() : "nfc")
                .confidence(req.confidence())
                .resultStatus(req.resultStatus())
                .deviceId(req.deviceId())
                .timestamp(req.timestampEpoch() != null
                        ? Instant.ofEpochSecond(req.timestampEpoch())
                        : Instant.now())
                .build());
    }
}
