package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;

/** 识别记录上报入参（契约 §3.8）：新增 packId / recognitionMode / confidence 预留字段。 */
public record RecognitionRequest(
        @NotBlank String id,
        @NotBlank String medicineId,
        String packId,
        String nfcUid,
        String recognitionMode,
        Double confidence,
        @NotBlank String resultStatus,
        String deviceId,
        Long timestampEpoch
) {}
