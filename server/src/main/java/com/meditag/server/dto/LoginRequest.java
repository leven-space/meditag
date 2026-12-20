package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** 登录：手机号 + 验证码。 */
public record LoginRequest(
        @NotBlank
        @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
        String phone,
        @NotBlank
        @Pattern(regexp = "\\d{6}", message = "验证码为 6 位数字")
        String code
) {}
