package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;

public record DeviceLogRequest(
        @NotBlank String id,
        String deviceId,
        @NotBlank String level,
        String event,
        String message,
        Long timestampEpoch
) {}
