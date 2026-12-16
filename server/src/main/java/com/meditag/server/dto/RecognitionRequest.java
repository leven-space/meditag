package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;

/** 识别记录上报入参。 */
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
