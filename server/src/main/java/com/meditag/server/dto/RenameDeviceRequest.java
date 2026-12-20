package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 设备改名。 */
public record RenameDeviceRequest(
        @NotBlank
        @Size(max = 30, message = "设备名最多 30 字")
        String name
) {}
