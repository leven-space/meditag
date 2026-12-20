package com.meditag.server.service;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.config.ConfigDefinition;
import com.meditag.server.config.ConfigKeys;
import com.meditag.server.config.ConfigType;
import com.meditag.server.config.SecretDefinitions;
import com.meditag.server.domain.AdminAuditLog;
import com.meditag.server.domain.AppUser;
import com.meditag.server.domain.SystemConfig;
import com.meditag.server.dto.*;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.AdminAuditLogRepository;
import com.meditag.server.repository.AppUserRepository;
import com.meditag.server.repository.SystemConfigRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 后台配置中心：配置项/密钥的增删改与审计。
 * 只负责管理面逻辑；密钥加密与运行时读取分别由 SecretStore / RuntimeConfigService 承担。
 */
@Service
public class AdminConfigService {

    private static final List<EnvOnlyItemView> ENV_ONLY = List.of(
            new EnvOnlyItemView("DB_URL / DB_USER / DB_PASSWORD", "数据库连接",
                    "数据源在启动最早阶段就要建立连接，不能存放在尚未连接的数据库里；属于部署基础设施凭据"),
            new EnvOnlyItemView("MEDTAG_MASTER_KEY", "密钥主密钥",
                    "用于 AES-GCM 解密数据库中的密钥；主密钥不能和被它加密的数据放在一起，只能由部署环境注入"),
            new EnvOnlyItemView("DASHSCOPE_API_KEY", "DashScope API Key（环境兜底）",
                    "后台录入的加密密钥优先；环境变量仅作旧部署兜底与本地无配置启动，界面只显示掩码"),
            new EnvOnlyItemView("SPRING_PROFILES_ACTIVE", "运行 Profile",
                    "启动期决定加载哪套配置，运行期不可热改，需重启"),
            new EnvOnlyItemView("SERVER_PORT", "服务端口",
                    "监听端口在进程启动时绑定，修改需重启"),
            new EnvOnlyItemView("SMS_EXPOSE_CODE", "验证码回显调试开关",
                    "联调期把验证码回显给接口调用方的高风险开关，故意禁止在后台打开，只能由部署环境显式开启"),
            new EnvOnlyItemView("DASHSCOPE_AI_PROMPT_TEMPLATE", "提示词正文",
                    "提示词正文属于代码评审范围，保留在 application.yml；提示词版本号可在界面热改并随响应回带"),
            new EnvOnlyItemView("DASHSCOPE_CHAT_PATH", "AI 兼容接口路径",
                    "上游兼容路径属接口适配细节，保留在 application.yml；Base URL、模型异常时优先改界面配置"),
            new EnvOnlyItemView("SPRING_SERVLET_MULTIPART_* / MAX_IMAGES / MAX_IMAGE_BYTES", "上传大小上限",
                    "multipart 上限在启动时初始化，需与业务校验一起修改并重启"));

    private final SystemConfigRepository configRepository;
    private final AdminAuditLogRepository auditRepository;
    private final SecretStore secretStore;
    private final RuntimeConfigService runtimeConfig;
    private final AppUserRepository userRepository;
    private final Clock clock;

    public AdminConfigService(SystemConfigRepository configRepository,
                              AdminAuditLogRepository auditRepository,
                              SecretStore secretStore,
                              RuntimeConfigService runtimeConfig,
                              AppUserRepository userRepository,
                              Clock clock) {
        this.configRepository = configRepository;
        this.auditRepository = auditRepository;
        this.secretStore = secretStore;
        this.runtimeConfig = runtimeConfig;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    public AdminConfigResponse snapshot() {
        List<ConfigItemView> items = runtimeConfig.definitions().stream().map(this::toView).toList();
        return new AdminConfigResponse(items, secretStore.listViews(), ENV_ONLY);
    }

    @Transactional
    public ConfigItemView updateConfig(String key, String rawValue) {
        ConfigDefinition def = runtimeConfig.definition(key);
        if (def == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "未知的配置项");
        }
        String normalized = normalize(def, rawValue);
        String oldValue = runtimeConfig.effectiveValue(key);
        Actor actor = currentActor();
        Instant now = clock.instant();

        configRepository.save(SystemConfig.builder()
                .configKey(key)
                .configValue(normalized)
                .updatedAt(now)
                .updatedBy(actor.display())
                .build());
        runtimeConfig.putOverride(key, normalized);
        audit(actor, "CONFIG_UPDATE", key,
                MaskUtils.maskConfigValue(key, oldValue),
                MaskUtils.maskConfigValue(key, normalized), now);
        return toView(def);
    }

    @Transactional
    public SecretView setSecret(String key, String plaintext) {
        SecretDefinitions.require(key);
        SecretView before = secretStore.view(key);
        boolean existedInDatabase = secretStore.isDatabaseStored(key);
        Actor actor = currentActor();
        Instant now = clock.instant();

        SecretView after = secretStore.set(key, plaintext, actor.display());
        String action = existedInDatabase ? "SECRET_UPDATE" : "SECRET_CREATE";
        audit(actor, action, key, before.masked(), after.masked(), now);
        return after;
    }

    @Transactional
    public SecretView deleteSecret(String key) {
        SecretDefinitions.require(key);
        SecretView before = secretStore.view(key);
        Actor actor = currentActor();
        Instant now = clock.instant();

        SecretView after = secretStore.delete(key);
        audit(actor, "SECRET_DELETE", key, before.masked(), null, now);
        return after;
    }

    public List<AuditLogView> recentAudit(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return auditRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, safeLimit))
                .stream().map(AuditLogView::of).toList();
    }

    private ConfigItemView toView(ConfigDefinition def) {
        return new ConfigItemView(
                def.key(), def.group(), def.label(), def.description(),
                def.type().name(), runtimeConfig.effectiveValue(def.key()),
                runtimeConfig.source(def.key()), def.envVar(),
                def.sensitive(), def.hotReload());
    }

    private String normalize(ConfigDefinition def, String rawValue) {
        String value = rawValue == null ? "" : rawValue.trim();
        if (value.isEmpty()) {
            throw validation("配置值不能为空");
        }
        return switch (def.type()) {
            case BOOLEAN -> normalizeBoolean(value);
            case INT -> normalizeInt(def, value);
            case URL -> normalizeUrl(value);
            case ORIGIN_LIST -> normalizeOrigins(value);
            case CODE -> normalizeCode(value);
            case STRING -> normalizeString(value);
        };
    }

    private String normalizeBoolean(String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        if (!lower.equals("true") && !lower.equals("false")) {
            throw validation("仅支持 true 或 false");
        }
        return lower;
    }

    private String normalizeInt(ConfigDefinition def, String value) {
        int parsed;
        try {
            parsed = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw validation("请输入整数");
        }
        if ((def.min() != null && parsed < def.min())
                || (def.max() != null && parsed > def.max())) {
            throw validation("取值范围需在 " + def.min() + " – " + def.max() + " 之间");
        }
        return String.valueOf(parsed);
    }

    private String normalizeUrl(String value) {
        URI uri;
        try {
            uri = new URI(value);
        } catch (Exception e) {
            throw validation("不是合法的 URL");
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
            throw validation("URL 必须以 http:// 或 https:// 开头");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw validation("URL 缺少主机名");
        }
        if (uri.getUserInfo() != null) {
            throw validation("URL 不允许包含用户信息");
        }
        return value;
    }

    private String normalizeOrigins(String value) {
        String[] parts = value.split(",");
        StringBuilder normalized = new StringBuilder();
        for (String part : parts) {
            String origin = part.trim();
            if (origin.isEmpty()) {
                continue;
            }
            if (origin.contains("*")) {
                throw validation("CORS 来源禁止使用通配符 *");
            }
            URI uri;
            try {
                uri = new URI(origin);
            } catch (Exception e) {
                throw validation("CORS 来源格式不正确：" + origin);
            }
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                    || uri.getHost() == null || uri.getHost().isBlank()) {
                throw validation("CORS 来源必须形如 http://host:port：" + origin);
            }
            String path = uri.getPath();
            if ((path != null && !path.isEmpty() && !path.equals("/"))
                    || uri.getQuery() != null || uri.getFragment() != null || uri.getUserInfo() != null) {
                throw validation("CORS 来源只填写 协议://主机:端口，不要带路径或参数");
            }
            if (normalized.length() > 0) {
                normalized.append(',');
            }
            normalized.append(origin);
        }
        if (normalized.length() == 0) {
            throw validation("至少填写一个 CORS 允许来源");
        }
        return normalized.toString();
    }

    private String normalizeCode(String value) {
        if (!value.matches("\\d{6}")) {
            throw validation("固定验证码必须是 6 位数字");
        }
        return value;
    }

    private String normalizeString(String value) {
        if (value.length() > 255) {
            throw validation("长度不能超过 255 个字符");
        }
        return value;
    }

    private ApiException validation(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    private Actor currentActor() {
        String userId = AuthContext.userId();
        AppUser user = userRepository.findById(userId).orElse(null);
        String maskedPhone = user == null ? null : MaskUtils.maskPhone(user.getPhone());
        String nickname = user == null ? null : user.getNickname();
        String display = maskedPhone != null ? maskedPhone : userId;
        return new Actor(userId, maskedPhone, nickname, display);
    }

    private void audit(Actor actor, String action, String target,
                       String oldMasked, String newMasked, Instant now) {
        auditRepository.save(AdminAuditLog.builder()
                .id(UUID.randomUUID().toString())
                .actorUserId(actor.userId())
                .actorPhone(actor.maskedPhone())
                .actorName(actor.nickname())
                .action(action)
                .target(target)
                .oldValueMasked(truncate(oldMasked))
                .newValueMasked(truncate(newMasked))
                .createdAt(now)
                .build());
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 512 ? value.substring(0, 512) : value;
    }

    private record Actor(String userId, String maskedPhone, String nickname, String display) {
    }
}
