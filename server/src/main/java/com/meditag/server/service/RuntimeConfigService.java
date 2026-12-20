package com.meditag.server.service;

import com.meditag.server.config.AiProperties;
import com.meditag.server.config.ConfigDefinition;
import com.meditag.server.config.ConfigKeys;
import com.meditag.server.config.ConfigType;
import com.meditag.server.config.SecretDefinitions;
import com.meditag.server.domain.SystemConfig;
import com.meditag.server.repository.SystemConfigRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 运行时配置：数据库覆盖值（内存缓存，修改即生效）+ 环境变量/application.yml 默认值。
 * AI/TTS 调用每次取当前快照，CORS、Cookie Secure、固定验证码等也实时读取。
 */
@Service
public class RuntimeConfigService implements AiSettingsSupplier {

    private final SystemConfigRepository repository;
    private final SecretStore secretStore;
    private final AiProperties defaults;
    private final Environment environment;

    private final List<ConfigDefinition> definitions;
    private final Map<String, ConfigDefinition> definitionMap = new LinkedHashMap<>();
    private final Map<String, String> overrides = new ConcurrentHashMap<>();

    public RuntimeConfigService(SystemConfigRepository repository, SecretStore secretStore,
                                AiProperties defaults, Environment environment) {
        this.repository = repository;
        this.secretStore = secretStore;
        this.defaults = defaults;
        this.environment = environment;
        this.definitions = buildDefinitions();
        for (ConfigDefinition def : definitions) {
            definitionMap.put(def.key(), def);
        }
    }

    @PostConstruct
    public void reload() {
        overrides.clear();
        for (SystemConfig config : repository.findAll()) {
            if (definitionMap.containsKey(config.getConfigKey())
                    && config.getConfigValue() != null
                    && !config.getConfigValue().isBlank()) {
                overrides.put(config.getConfigKey(), config.getConfigValue());
            }
        }
    }

    private List<ConfigDefinition> buildDefinitions() {
        List<ConfigDefinition> list = new ArrayList<>();
        list.add(new ConfigDefinition(ConfigKeys.AI_BASE_URL, "AI 识别", "百炼 Base URL",
                "上游 OpenAI 兼容入口的 Host/Base；修改后下一次识别立即使用",
                ConfigType.URL, "DASHSCOPE_BASE_URL", nonBlank(defaults.baseUrl(), ""),
                false, true, null, null));
        list.add(new ConfigDefinition(ConfigKeys.AI_MODEL, "AI 识别", "识别模型名",
                "多模态识别模型；响应会回带实际使用的模型名",
                ConfigType.STRING, "DASHSCOPE_AI_MODEL", defaults.modelOrDefault(),
                false, true, null, null));
        list.add(new ConfigDefinition(ConfigKeys.AI_PROMPT_VERSION, "AI 识别", "提示词版本",
                "提示词模板改动时同步升级；响应会回带版本便于追溯",
                ConfigType.STRING, "DASHSCOPE_AI_PROMPT_VERSION", defaults.promptVersionOrDefault(),
                false, true, null, null));
        list.add(new ConfigDefinition(ConfigKeys.AI_TIMEOUT_SECONDS, "AI 识别", "调用超时（秒）",
                "单次 AI/TTS 上游调用超时时间，1–600 秒",
                ConfigType.INT, "meditag.ai.timeout-seconds",
                String.valueOf(defaults.timeoutSecondsOrDefault()), false, true, 1, 600));
        list.add(new ConfigDefinition(ConfigKeys.AI_RATE_LIMIT_MAX_REQUESTS, "AI 识别", "限流阈值（次）",
                "单身份在窗口内允许的最大识别调用次数，1–10000",
                ConfigType.INT, "meditag.ai.rate-limit.max-requests",
                String.valueOf(defaults.rateLimitRequestsOrDefault()), false, true, 1, 10000));
        list.add(new ConfigDefinition(ConfigKeys.AI_RATE_LIMIT_WINDOW_SECONDS, "AI 识别", "限流窗口（秒）",
                "限流滑动窗口长度，1–3600 秒",
                ConfigType.INT, "meditag.ai.rate-limit.window-seconds",
                String.valueOf(defaults.rateLimitWindowSecondsOrDefault()), false, true, 1, 3600));
        list.add(new ConfigDefinition(ConfigKeys.TTS_ENDPOINT, "语音播报", "TTS 接口地址",
                "DashScope 同步语音合成接口地址，修改后下一次播报立即使用",
                ConfigType.URL, "DASHSCOPE_TTS_ENDPOINT", nonBlank(defaults.speechEndpoint(), ""),
                false, true, null, null));
        list.add(new ConfigDefinition(ConfigKeys.TTS_MODEL, "语音播报", "TTS 模型",
                "语音合成模型名，例如 qwen3-tts-flash",
                ConfigType.STRING, "DASHSCOPE_TTS_MODEL", nonBlank(defaults.speechModel(), "qwen3-tts-flash"),
                false, true, null, null));
        list.add(new ConfigDefinition(ConfigKeys.TTS_VOICE, "语音播报", "TTS 音色",
                "语音合成音色名，例如 Cherry",
                ConfigType.STRING, "DASHSCOPE_TTS_VOICE", nonBlank(defaults.speechVoice(), "Cherry"),
                false, true, null, null));
        list.add(new ConfigDefinition(ConfigKeys.WEB_ALLOWED_ORIGINS, "网页与安全", "CORS 允许来源",
                "允许携带 Cookie 的网页来源，多个用英文逗号分隔，禁止使用 *",
                ConfigType.ORIGIN_LIST, "WEB_ALLOWED_ORIGINS",
                envString("meditag.web.allowed-origins", "http://localhost:5173"),
                false, true, null, null));
        list.add(new ConfigDefinition(ConfigKeys.AUTH_COOKIE_SECURE, "网页与安全", "Cookie Secure 开关",
                "true 时网页会话 Cookie 仅通过 HTTPS 发送；生产 HTTPS 必须开启",
                ConfigType.BOOLEAN, "AUTH_COOKIE_SECURE",
                envString("meditag.auth.cookie-secure", "false"),
                false, true, null, null));
        list.add(new ConfigDefinition(ConfigKeys.SMS_FIXED_CODE_ENABLED, "短信验证码", "固定验证码开关",
                "开启后登录/注册统一使用固定验证码；上线前应关闭",
                ConfigType.BOOLEAN, "SMS_FIXED_CODE_ENABLED",
                envString("meditag.sms.fixed-code-enabled", "true"),
                false, true, null, null));
        list.add(new ConfigDefinition(ConfigKeys.SMS_FIXED_CODE, "短信验证码", "固定验证码",
                "6 位数字；仅在固定验证码开启时生效。审计只记录掩码",
                ConfigType.CODE, "SMS_FIXED_CODE",
                envString("meditag.sms.fixed-code", "888888"),
                true, true, null, null));
        return list;
    }

    private String envString(String property, String fallback) {
        String value = environment.getProperty(property);
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String nonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    public List<ConfigDefinition> definitions() {
        return definitions;
    }

    public ConfigDefinition definition(String key) {
        return definitionMap.get(key);
    }

    public String effectiveValue(String key) {
        ConfigDefinition def = definitionMap.get(key);
        if (def == null) {
            return "";
        }
        String override = overrides.get(key);
        if (override != null) {
            return override;
        }
        return def.defaultValue() == null ? "" : def.defaultValue();
    }

    public String source(String key) {
        return overrides.containsKey(key) ? "database" : "environment";
    }

    public boolean isOverridden(String key) {
        return overrides.containsKey(key);
    }

    public void putOverride(String key, String value) {
        overrides.put(key, value);
    }

    @Override
    public AiProperties current() {
        String apiKey = secretStore.resolve(SecretDefinitions.DASHSCOPE_API_KEY).orElse("");
        int timeout = intValue(ConfigKeys.AI_TIMEOUT_SECONDS, defaults.timeoutSecondsOrDefault());
        int maxRequests = intValue(ConfigKeys.AI_RATE_LIMIT_MAX_REQUESTS,
                defaults.rateLimitRequestsOrDefault());
        int windowSeconds = intValue(ConfigKeys.AI_RATE_LIMIT_WINDOW_SECONDS,
                defaults.rateLimitWindowSecondsOrDefault());
        return new AiProperties(
                apiKey,
                effectiveValue(ConfigKeys.AI_BASE_URL),
                defaults.chatPath(),
                effectiveValue(ConfigKeys.AI_MODEL),
                effectiveValue(ConfigKeys.AI_PROMPT_VERSION),
                defaults.promptTemplate(),
                defaults.maxImages(),
                defaults.maxImageBytes(),
                timeout,
                new AiProperties.RateLimit(maxRequests, windowSeconds),
                effectiveValue(ConfigKeys.TTS_ENDPOINT),
                effectiveValue(ConfigKeys.TTS_MODEL),
                effectiveValue(ConfigKeys.TTS_VOICE));
    }

    private int intValue(String key, int fallback) {
        try {
            return Integer.parseInt(effectiveValue(key).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public List<String> allowedOrigins() {
        String raw = effectiveValue(ConfigKeys.WEB_ALLOWED_ORIGINS);
        List<String> origins = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                origins.add(trimmed);
            }
        }
        return origins;
    }

    public boolean cookieSecure() {
        return Boolean.parseBoolean(effectiveValue(ConfigKeys.AUTH_COOKIE_SECURE));
    }

    public boolean smsFixedCodeEnabled() {
        return Boolean.parseBoolean(effectiveValue(ConfigKeys.SMS_FIXED_CODE_ENABLED));
    }

    public String smsFixedCode() {
        return effectiveValue(ConfigKeys.SMS_FIXED_CODE);
    }

    /** 开发调试回显验证码开关：故意只允许环境变量控制，不做成后台可改。 */
    public boolean smsExposeCode() {
        return Boolean.parseBoolean(envString("meditag.sms.expose-code", "false"));
    }
}
