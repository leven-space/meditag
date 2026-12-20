package com.meditag.server.dto;

/** 配对结果：deviceToken 仅此一次明文返回。 */
public record PairDeviceResponse(
        String deviceId,
        String deviceToken,
        String familyId,
        String name
) {}
