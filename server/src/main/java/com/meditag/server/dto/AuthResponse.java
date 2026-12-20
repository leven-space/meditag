package com.meditag.server.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;

/**
 * 注册/登录/刷新响应：会话信息。
 * 令牌只通过 HttpOnly Cookie 下发，不回显到 JSON，避免 XSS 直接窃取刷新令牌。
 */
public record AuthResponse(
        UserView user,
        String currentFamilyId,
        List<FamilyView> families,
        @JsonIgnore String accessToken,
        @JsonIgnore String refreshToken
) {}
