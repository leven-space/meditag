package com.meditag.server.config;

/**
 * 单项配置元数据。
 * defaultValue 来自环境变量/application.yml 的启动默认值；数据库覆盖后以数据库为准。
 */
public record ConfigDefinition(
        String key,
        String group,
        String label,
        String description,
        ConfigType type,
        String envVar,
        String defaultValue,
        boolean sensitive,
        boolean hotReload,
        Integer min,
        Integer max
) {
}
