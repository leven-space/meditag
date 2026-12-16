package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;

/** 板级状态更新：仅允许 opened / used_up。 */
public record PackUpdateRequest(
        @NotBlank
        @Pattern(regexp = "opened|used_up", message = "status 仅支持 opened 或 used_up")
        String status,
        Instant openedAt
) {}
