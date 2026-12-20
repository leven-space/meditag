package com.meditag.server.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;

import java.time.Duration;

/** 网页会话 Cookie 约定：HttpOnly + SameSite=Lax，生产开启 Secure。 */
public final class AuthCookies {

    public static final String ACCESS = "mt_at";
    public static final String REFRESH = "mt_rt";

    private AuthCookies() {
    }

    public static ResponseCookie access(String token, Duration maxAge, boolean secure) {
        return base(ACCESS, token, maxAge, secure);
    }

    public static ResponseCookie refresh(String token, Duration maxAge, boolean secure) {
        return base(REFRESH, token, maxAge, secure);
    }

    public static ResponseCookie clear(String name, boolean secure) {
        return base(name, "", Duration.ZERO, secure);
    }

    private static ResponseCookie base(String name, String value, Duration maxAge, boolean secure) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build();
    }

    public static String read(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
