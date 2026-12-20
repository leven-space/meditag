package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 新建家庭。 */
public record CreateFamilyRequest(
        @NotBlank
        @Size(max = 30, message = "家庭名称最多 30 字")
        String name
) {}
