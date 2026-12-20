package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.auth.AuthCookies;
import com.meditag.server.dto.*;
import com.meditag.server.service.AuthService;
import com.meditag.server.service.SmsCodeService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 网页账号：手机号 + 短信验证码，无密码；会话用 HttpOnly Cookie。 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final SmsCodeService smsCodeService;

    @Value("${meditag.auth.cookie-secure:false}")
    private boolean cookieSecure;

    @PostMapping("/sms-code")
    public SmsCodeResponse smsCode(@Valid @RequestBody SmsCodeRequest req) {
        return smsCodeService.send(req.phone(), req.scene());
    }

    @PostMapping("/register")
    public AuthResponse register(@Valid @RequestBody RegisterRequest req,
                                 HttpServletRequest request, HttpServletResponse response) {
        AuthResponse body = authService.register(req, request.getHeader(HttpHeaders.USER_AGENT));
        writeCookies(response, body);
        return body;
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req,
                              HttpServletRequest request, HttpServletResponse response) {
        AuthResponse body = authService.login(req, request.getHeader(HttpHeaders.USER_AGENT));
        writeCookies(response, body);
        return body;
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@RequestBody(required = false) RefreshRequest req,
                                HttpServletRequest request, HttpServletResponse response) {
        String token = req != null && req.refreshToken() != null
                ? req.refreshToken()
                : AuthCookies.read(request, AuthCookies.REFRESH);
        AuthResponse body = authService.refresh(token, request.getHeader(HttpHeaders.USER_AGENT));
        writeCookies(response, body);
        return body;
    }

    /** 幂等登出：即使 access 已过期也允许清除 Cookie 并吊销 refresh 会话。 */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        authService.logoutByRefreshToken(AuthCookies.read(request, AuthCookies.REFRESH));
        response.addHeader(HttpHeaders.SET_COOKIE,
                AuthCookies.clear(AuthCookies.ACCESS, cookieSecure).toString());
        response.addHeader(HttpHeaders.SET_COOKIE,
                AuthCookies.clear(AuthCookies.REFRESH, cookieSecure).toString());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public MeResponse me() {
        return authService.me(AuthContext.userId(), AuthContext.sessionId());
    }

    private void writeCookies(HttpServletResponse response, AuthResponse body) {
        response.addHeader(HttpHeaders.SET_COOKIE, AuthCookies
                .access(body.accessToken(), AuthService.accessTtl(), cookieSecure).toString());
        response.addHeader(HttpHeaders.SET_COOKIE, AuthCookies
                .refresh(body.refreshToken(), AuthService.refreshTtl(), cookieSecure).toString());
    }
}
