package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SetSecretRequest(
        @NotBlank(message = "密钥值不能为空")
        @Size(max = 2048, message = "密钥值过长")
        String value
) {
}
