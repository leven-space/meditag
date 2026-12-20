package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateConfigRequest(
        @NotBlank(message = "配置值不能为空")
        @Size(max = 4000, message = "配置值过长")
        String value
) {
}
