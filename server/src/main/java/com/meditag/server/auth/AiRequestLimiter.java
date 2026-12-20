package com.meditag.server.auth;

import com.meditag.server.config.AiProperties;
import com.meditag.server.exception.ApiException;
import com.meditag.server.service.AiSettingsSupplier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AI 识别调用限流：按身份（设备/用户）滑动窗口计数，防止误触或恶意刷额度。
 * 阈值与窗口每次实时读取配置中心；单实例内存实现（当前单机部署），多实例部署时应换成 Redis 计数器。
 */
@Component
public class AiRequestLimiter {

    private final Clock clock;
    private final AiSettingsSupplier settings;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public AiRequestLimiter(Clock clock, AiSettingsSupplier settings) {
        this.clock = clock;
        this.settings = settings;
    }

    /** 计入一次调用；超限抛 429 AI_RATE_LIMITED。 */
    public void check(String principalKey) {
        Instant now = clock.instant();
        AiProperties properties = settings.current();
        int maxRequests = properties.rateLimitRequestsOrDefault();
        int windowSeconds = properties.rateLimitWindowSecondsOrDefault();
        Window window = windows.compute(principalKey, (key, old) -> {
            if (old == null || old.startedAt.plusSeconds(windowSeconds).isBefore(now)) {
                return new Window(now, 1);
            }
            return new Window(old.startedAt, old.count + 1);
        });
        if (window.count > maxRequests) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_RATE_LIMITED",
                    "识别太频繁了，请稍后再试");
        }
    }

    private record Window(Instant startedAt, int count) {
    }
}
