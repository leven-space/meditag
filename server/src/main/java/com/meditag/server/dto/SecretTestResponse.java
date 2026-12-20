package com.meditag.server.dto;

/** 密钥连通性测试结果：仅返回状态与耗时，绝不返回密钥或上游响应体。 */
public record SecretTestResponse(
        boolean ok,
        String message,
        long latencyMs,
        Integer httpStatus
) {
}
