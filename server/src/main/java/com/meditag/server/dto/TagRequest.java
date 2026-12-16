package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

/** 标签入参：uid 为标签内写入的唯一内容。 */
public record TagRequest(
        @NotBlank String uid,
        String writeStatus,
        Instant writtenAt
) {}
