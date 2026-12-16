package com.meditag.server.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 实物板入参（可携带该板的唯一标签）。 */
public record PackRequest(
        @NotBlank String id,
        @NotNull @Min(1) Integer packIndex,
        @Valid TagRequest tag
) {}
