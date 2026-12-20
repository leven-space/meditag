package com.meditag.server.service;

import com.meditag.server.auth.TokenCodec;
import com.meditag.server.domain.AppUser;
import com.meditag.server.domain.AuthSession;
import com.meditag.server.domain.Family;
import com.meditag.server.dto.*;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.AppUserRepository;
import com.meditag.server.repository.AuthSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 账号与会话：手机号 + 短信验证码，不设密码。
 * 会话保存 currentFamilyId，支撑「一人多家庭 + 切换」。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final Duration ACCESS_TTL = Duration.ofHours(2);
    private static final Duration REFRESH_TTL = Duration.ofDays(30);

    private final AppUserRepository userRepository;
    private final AuthSessionRepository sessionRepository;
    private final FamilyService familyService;
    private final SmsCodeService smsCodeService;
    private final Clock clock;

    @Transactional
    public AuthResponse register(RegisterRequest req, String userAgent) {
        smsCodeService.verify(req.phone(), "register", req.code());
        if (userRepository.existsByPhone(req.phone())) {
            throw new ApiException(HttpStatus.CONFLICT, "PHONE_ALREADY_REGISTERED",
                    "该手机号已注册，请直接登录");
        }
        Instant now = clock.instant();
        String nickname = (req.nickname() == null || req.nickname().isBlank())
                ? "家人" : req.nickname().trim();
        AppUser user = userRepository.save(AppUser.builder()
                .id(UUID.randomUUID().toString())
                .phone(req.phone())
                .nickname(nickname)
                .status("active")
                .createdAt(now)
                .lastLoginAt(now)
                .build());

        String familyName = (req.familyName() == null || req.familyName().isBlank())
                ? nickname + "的家" : req.familyName();
        Family family = familyService.create(user.getId(), familyName);
        return issue(user, family.getId(), userAgent);
    }

    @Transactional
    public AuthResponse login(LoginRequest req, String userAgent) {
        smsCodeService.verify(req.phone(), "login", req.code());
        AppUser user = userRepository.findByPhone(req.phone())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND",
                        "该手机号还未注册"));
        if (!"active".equals(user.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "账号已停用");
        }
        user.setLastLoginAt(clock.instant());
        userRepository.save(user);
        return issue(user, familyService.firstFamilyId(user.getId()), userAgent);
    }

    @Transactional
    public AuthResponse refresh(String refreshToken, String userAgent) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw invalidRefresh();
        }
        AuthSession session = sessionRepository
                .findByRefreshTokenHashAndRevokedAtIsNull(TokenCodec.sha256(refreshToken))
                .filter(s -> s.getRefreshExpiresAt() != null
                        && s.getRefreshExpiresAt().isAfter(clock.instant()))
                .orElseThrow(this::invalidRefresh);
        AppUser user = userRepository.findById(session.getUserId())
                .orElseThrow(this::invalidRefresh);
        Tokens tokens = Tokens.fresh();
        applyTokens(session, tokens);
        session.setLastSeenAt(clock.instant());
        session.setUserAgent(userAgent);
        sessionRepository.save(session);
        return response(user, session, tokens);
    }

    @Transactional
    public void logout(String sessionId) {
        sessionRepository.findById(sessionId).ifPresent(session -> {
            session.setRevokedAt(clock.instant());
            sessionRepository.save(session);
        });
    }

    /** access 已过期时仍可按 refresh token 吊销会话，避免登出请求被拦截后 Cookie 残留。 */
    @Transactional
    public void logoutByRefreshToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        sessionRepository.findByRefreshTokenHashAndRevokedAtIsNull(TokenCodec.sha256(refreshToken))
                .ifPresent(session -> {
                    session.setRevokedAt(clock.instant());
                    sessionRepository.save(session);
                });
    }

    @Transactional
    public MeResponse me(String userId, String sessionId) {
        AppUser user = userRepository.findById(userId).orElseThrow(this::unauthorized);
        AuthSession session = sessionRepository.findById(sessionId).orElseThrow(this::unauthorized);
        List<FamilyView> families = familyService.listForUser(userId);
        String current = resolveCurrentFamily(session, families);
        return new MeResponse(UserView.of(user), current, families);
    }

    @Transactional
    public MeResponse switchFamily(String userId, String sessionId, String familyId) {
        familyService.requireMember(userId, familyId);
        AuthSession session = sessionRepository.findById(sessionId).orElseThrow(this::unauthorized);
        session.setCurrentFamilyId(familyId);
        session.setLastSeenAt(clock.instant());
        sessionRepository.save(session);
        return me(userId, sessionId);
    }

    private AuthResponse issue(AppUser user, String familyId, String userAgent) {
        Tokens tokens = Tokens.fresh();
        Instant now = clock.instant();
        AuthSession session = AuthSession.builder()
                .id(UUID.randomUUID().toString())
                .userId(user.getId())
                .accessTokenHash(TokenCodec.sha256(tokens.access()))
                .refreshTokenHash(TokenCodec.sha256(tokens.refresh()))
                .accessExpiresAt(now.plus(ACCESS_TTL))
                .refreshExpiresAt(now.plus(REFRESH_TTL))
                .currentFamilyId(familyId)
                .createdAt(now)
                .lastSeenAt(now)
                .userAgent(userAgent)
                .build();
        sessionRepository.save(session);
        return response(user, session, tokens);
    }

    private AuthResponse response(AppUser user, AuthSession session, Tokens tokens) {
        List<FamilyView> families = familyService.listForUser(user.getId());
        String current = resolveCurrentFamily(session, families);
        return new AuthResponse(UserView.of(user), current, families,
                tokens.access(), tokens.refresh());
    }

    /** 会话家庭失效时回退到第一个家庭并写回会话。 */
    private String resolveCurrentFamily(AuthSession session, List<FamilyView> families) {
        String current = session.getCurrentFamilyId();
        boolean valid = current != null
                && families.stream().anyMatch(f -> Objects.equals(f.id(), current));
        if (valid) {
            return current;
        }
        String fallback = families.isEmpty() ? null : families.get(0).id();
        if (!Objects.equals(current, fallback)) {
            session.setCurrentFamilyId(fallback);
            sessionRepository.save(session);
        }
        return fallback;
    }

    private void applyTokens(AuthSession session, Tokens tokens) {
        Instant now = clock.instant();
        session.setAccessTokenHash(TokenCodec.sha256(tokens.access()));
        session.setRefreshTokenHash(TokenCodec.sha256(tokens.refresh()));
        session.setAccessExpiresAt(now.plus(ACCESS_TTL));
        session.setRefreshExpiresAt(now.plus(REFRESH_TTL));
    }

    private ApiException invalidRefresh() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN",
                "登录已失效，请重新登录");
    }

    private ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "登录已失效，请重新登录");
    }

    public static Duration accessTtl() {
        return ACCESS_TTL;
    }

    public static Duration refreshTtl() {
        return REFRESH_TTL;
    }

    private record Tokens(String access, String refresh) {
        static Tokens fresh() {
            return new Tokens(TokenCodec.newToken(), TokenCodec.newToken());
        }
    }
}
