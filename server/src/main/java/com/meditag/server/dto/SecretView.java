package com.meditag.server.dto;

import java.time.Instant;

/** 密钥视图：只含掩码与来源，绝不包含密文或明文。 */
public record SecretView(
        String key,
        String label,
        String description,
        String envVar,
        boolean configured,
        String masked,
        String source,
        Instant updatedAt,
        String updatedBy
) {
}
