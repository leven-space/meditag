package com.meditag.server.dto;

import java.util.List;

/** 配置中心快照：可改配置项 + 密钥掩码视图 + 环境变量只读项。 */
public record AdminConfigResponse(
        List<ConfigItemView> items,
        List<SecretView> secrets,
        List<EnvOnlyItemView> envOnly
) {
}
