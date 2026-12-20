package com.meditag.server.auth;

import com.meditag.server.domain.AuthSession;
import com.meditag.server.domain.Device;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.AuthSessionRepository;
import com.meditag.server.repository.DeviceRepository;
import com.meditag.server.repository.FamilyMemberRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * 认证拦截器：解析 access token（Cookie 或 Bearer）或设备令牌，写入 {@link AuthContext}。
 * 设备令牌访问管理接口时返回 403；未认证返回 401。
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final AuthSessionRepository sessionRepository;
    private final DeviceRepository deviceRepository;
    private final FamilyMemberRepository familyMemberRepository;
    private final Clock clock;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String method = request.getMethod();
        String path = request.getRequestURI();

        if ("OPTIONS".equalsIgnoreCase(method) || isPublic(path)) {
            return true;
        }

        String bearer = bearerToken(request);
        String accessToken = bearer != null ? bearer : AuthCookies.read(request, AuthCookies.ACCESS);

        AuthContext.Principal principal = accessToken == null ? null : resolveUser(accessToken);
        if (principal == null && bearer != null) {
            principal = resolveDevice(bearer);
        }
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "登录已失效，请重新登录");
        }
        if (principal.isDevice() && !DeviceAccessPolicy.allowed(method, path)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "设备只能查询和录入，请在网页端操作");
        }
        AuthContext.set(principal);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        AuthContext.clear();
    }

    private Optional<AuthSession> validSession(String token) {
        return sessionRepository.findByAccessTokenHashAndRevokedAtIsNull(TokenCodec.sha256(token))
                .filter(s -> s.getAccessExpiresAt() != null
                        && s.getAccessExpiresAt().isAfter(clock.instant()));
    }

    private AuthContext.Principal resolveUser(String token) {
        return validSession(token).map(session -> {
            String familyId = session.getCurrentFamilyId();
            if (familyId == null || familyId.isBlank()) {
                familyId = familyMemberRepository.findByUserIdOrderByJoinedAtAsc(session.getUserId())
                        .stream().findFirst().map(m -> m.getFamilyId()).orElse(null);
            }
            return new AuthContext.Principal(AuthContext.Type.USER, session.getUserId(),
                    null, familyId, session.getId());
        }).orElse(null);
    }

    private AuthContext.Principal resolveDevice(String token) {
        return deviceRepository.findByTokenHashAndStatus(TokenCodec.sha256(token), "active")
                .map(this::touchDevice)
                .map(device -> new AuthContext.Principal(AuthContext.Type.DEVICE, null,
                        device.getId(), device.getFamilyId(), null))
                .orElse(null);
    }

    private Device touchDevice(Device device) {
        Instant now = clock.instant();
        boolean stale = device.getLastSeenAt() == null
                || device.getLastSeenAt().isBefore(now.minus(Duration.ofMinutes(1)));
        if (stale) {
            device.setLastSeenAt(now);
            deviceRepository.save(device);
        }
        return device;
    }

    private String bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            String value = header.substring("Bearer ".length()).trim();
            return value.isEmpty() ? null : value;
        }
        return null;
    }

    private boolean isPublic(String path) {
        return path.equals("/api/v1/auth/sms-code")
                || path.equals("/api/v1/auth/register")
                || path.equals("/api/v1/auth/login")
                || path.equals("/api/v1/auth/refresh")
                || path.equals("/api/v1/auth/logout")
                || path.equals("/api/v1/devices/pair")
                || path.equals("/error")
                || path.startsWith("/actuator/health")
                || path.startsWith("/v3/api-docs")
                || path.startsWith("/swagger-ui");
    }
}
