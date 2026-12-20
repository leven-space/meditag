package com.meditag.server.dto;

/** 验证码发送结果；debugCode 仅在开发环境显式开启时返回。 */
public record SmsCodeResponse(boolean sent, long expiresIn, String debugCode) {}
