package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** 发送短信验证码。 */
public record SmsCodeRequest(
        @NotBlank
        @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
        String phone,
        @NotBlank
        @Pattern(regexp = "register|login", message = "scene 仅支持 register 或 login")
        String scene
) {}
