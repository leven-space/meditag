package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;

public record RecognitionRequest(
        @NotBlank String id,
        @NotBlank String medicineId,
        String nfcUid,
        @NotBlank String resultStatus,
        String deviceId,
        Long timestampEpoch
) {}
