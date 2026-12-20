package com.meditag.server.service;

import com.meditag.server.config.AiProperties;

/** AI/TTS 运行时配置来源：每次调用取最新快照，配置中心修改后立即生效。 */
@FunctionalInterface
public interface AiSettingsSupplier {
    AiProperties current();
}
