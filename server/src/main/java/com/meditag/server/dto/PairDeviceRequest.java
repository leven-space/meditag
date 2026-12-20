package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 设备配对：凭 6 位配对码换取长期令牌。 */
public record PairDeviceRequest(
        @NotBlank
        @Pattern(regexp = "\\d{6}", message = "配对码为 6 位数字")
        String code,
        @Size(max = 30, message = "设备名最多 30 字")
        String name,
        @Size(max = 50, message = "型号最多 50 字")
        String model
) {}
