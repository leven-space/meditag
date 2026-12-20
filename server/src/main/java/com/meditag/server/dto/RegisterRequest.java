package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 注册：手机号 + 验证码，注册即建家庭。 */
public record RegisterRequest(
        @NotBlank
        @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
        String phone,
        @NotBlank
        @Pattern(regexp = "\\d{6}", message = "验证码为 6 位数字")
        String code,
        @Size(max = 20, message = "昵称最多 20 字")
        String nickname,
        @Size(max = 30, message = "家庭名称最多 30 字")
        String familyName
) {}
