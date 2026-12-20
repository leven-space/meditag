package com.meditag.server.dto;

/** 刷新令牌：优先读 Cookie，也允许请求体传 refreshToken。 */
public record RefreshRequest(String refreshToken) {}
