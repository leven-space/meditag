package com.meditag.server.dto;

import java.time.Instant;

/** 配对码：6 位数字，10 分钟有效。 */
public record PairingCodeResponse(String code, Instant expiresAt) {}
