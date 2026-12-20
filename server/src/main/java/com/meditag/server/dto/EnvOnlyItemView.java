package com.meditag.server.dto;

/** 仍只能通过环境变量/启动配置维护的项，展示给管理员了解边界与原因。 */
public record EnvOnlyItemView(
        String envVar,
        String label,
        String reason
) {
}
