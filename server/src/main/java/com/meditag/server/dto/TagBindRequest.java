package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;

/** 绑定/重绑标签入参（契约 §3.7）：以 uid 为主键 upsert 到 packId。 */
public record TagBindRequest(
        @NotBlank String uid,
        @NotBlank String packId,
        String writeStatus
) {}
