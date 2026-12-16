package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

/** 绑定/重绑标签 UID → packId（写坏重贴时）。 */
public record TagBindRequest(
        @NotBlank String uid,
        @NotBlank String packId,
        String writeStatus,
        Instant writtenAt
) {}
