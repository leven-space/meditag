package com.meditag.server.auth;

import com.meditag.server.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 配对码尝试限流：6 位数字在 10 分钟内可被枚举，必须按来源限制失败次数。
 * 单实例内存实现（当前单机部署）；多实例部署时应换成 Redis 计数器。
 */
@Component
@RequiredArgsConstructor
public class PairingAttemptLimiter {

    private static final int MAX_FAILURES = 8;
    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public void check(String clientKey) {
        Window window = windows.get(clientKey);
        if (window == null) {
            return;
        }
        Instant now = clock.instant();
        if (window.startedAt.plus(WINDOW).isBefore(now)) {
            windows.remove(clientKey);
            return;
        }
        if (window.failures >= MAX_FAILURES) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_PAIR_ATTEMPTS",
                    "配对尝试次数过多，请稍后再试");
        }
    }

    public void recordFailure(String clientKey) {
        Instant now = clock.instant();
        windows.compute(clientKey, (key, old) -> {
            if (old == null || old.startedAt.plus(WINDOW).isBefore(now)) {
                return new Window(now, 1);
            }
            return new Window(old.startedAt, old.failures + 1);
        });
    }

    public void reset(String clientKey) {
        windows.remove(clientKey);
    }

    private record Window(Instant startedAt, int failures) {
    }
}
