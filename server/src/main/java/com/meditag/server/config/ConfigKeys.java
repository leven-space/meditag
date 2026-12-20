package com.meditag.server.config;

/** 配置中心可覆盖的配置键（数据库值优先于环境变量/application.yml 默认值）。 */
public final class ConfigKeys {

    public static final String AI_BASE_URL = "ai.baseUrl";
    public static final String AI_MODEL = "ai.model";
    public static final String AI_PROMPT_VERSION = "ai.promptVersion";
    public static final String AI_TIMEOUT_SECONDS = "ai.timeoutSeconds";
    public static final String AI_RATE_LIMIT_MAX_REQUESTS = "ai.rateLimit.maxRequests";
    public static final String AI_RATE_LIMIT_WINDOW_SECONDS = "ai.rateLimit.windowSeconds";
    public static final String TTS_ENDPOINT = "tts.endpoint";
    public static final String TTS_MODEL = "tts.model";
    public static final String TTS_VOICE = "tts.voice";
    public static final String WEB_ALLOWED_ORIGINS = "web.allowedOrigins";
    public static final String AUTH_COOKIE_SECURE = "auth.cookieSecure";
    public static final String SMS_FIXED_CODE_ENABLED = "sms.fixedCodeEnabled";
    public static final String SMS_FIXED_CODE = "sms.fixedCode";

    private ConfigKeys() {
    }
}
