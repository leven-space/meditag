package com.meditag.server.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 追加实物板入参（契约 §3.5）。 */
public record PackAppendRequest(
        @NotBlank String id,
        @NotBlank String medicineId,
        @NotNull @Min(1) Integer packIndex,
        String tagUid,
        String writeStatus
) {}
