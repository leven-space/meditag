package com.meditag.server.dto;

/** 配置中心单项视图：敏感项（如固定验证码）值在界面可见，但审计只记掩码。 */
public record ConfigItemView(
        String key,
        String group,
        String label,
        String description,
        String type,
        String value,
        String source,
        String envVar,
        boolean sensitive,
        boolean hotReload
) {
}
