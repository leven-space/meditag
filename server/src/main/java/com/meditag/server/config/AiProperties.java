package com.meditag.server.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 百炼（DashScope）AI 配置：地址、模型、提示词模板与调用限制。
 * Key 只从环境变量注入，禁止在代码或日志中出现。
 */
@ConfigurationProperties(prefix = "meditag.ai")
public record AiProperties(
        String apiKey,
        String baseUrl,
        String chatPath,
        String model,
        String promptVersion,
        String promptTemplate,
        int maxImages,
        long maxImageBytes,
        int timeoutSeconds,
        RateLimit rateLimit,
        String speechEndpoint,
        String speechModel,
        String speechVoice
) {

    /** 单实例内存限流参数：默认每身份 60 秒 10 次。 */
    public record RateLimit(int maxRequests, int windowSeconds) {
    }

    public boolean configured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public String chatUrl() {
        String base = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        String path = chatPath == null || chatPath.isBlank()
                ? "/compatible-mode/v1/chat/completions" : chatPath;
        return base + (path.startsWith("/") ? path : "/" + path);
    }

    public int maxImagesOrDefault() {
        return maxImages > 0 ? maxImages : 4;
    }

    public long maxImageBytesOrDefault() {
        return maxImageBytes > 0 ? maxImageBytes : 8L * 1024 * 1024;
    }

    public int timeoutSecondsOrDefault() {
        return timeoutSeconds > 0 ? timeoutSeconds : 60;
    }

    public int rateLimitRequestsOrDefault() {
        return rateLimit != null && rateLimit.maxRequests() > 0 ? rateLimit.maxRequests() : 10;
    }

    public int rateLimitWindowSecondsOrDefault() {
        return rateLimit != null && rateLimit.windowSeconds() > 0 ? rateLimit.windowSeconds() : 60;
    }

    public String modelOrDefault() {
        return model == null || model.isBlank() ? "qwen4-max" : model;
    }

    public String promptVersionOrDefault() {
        return promptVersion == null || promptVersion.isBlank() ? "v1" : promptVersion;
    }
}
