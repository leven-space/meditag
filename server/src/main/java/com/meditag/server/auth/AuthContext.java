package com.meditag.server.auth;

import com.meditag.server.exception.ApiException;
import org.springframework.http.HttpStatus;

/**
 * 请求级认证上下文（ThreadLocal）：只区分「登录用户」与「设备」两类身份。
 * 业务层通过 {@link #familyId()} 取当前租户，禁止再从请求参数取 familyId。
 */
public final class AuthContext {

    public enum Type { USER, DEVICE }

    public record Principal(Type type, String userId, String deviceId,
                            String familyId, String sessionId) {
        public boolean isDevice() {
            return type == Type.DEVICE;
        }
    }

    private static final ThreadLocal<Principal> HOLDER = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void set(Principal principal) {
        HOLDER.set(principal);
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static Principal current() {
        Principal p = HOLDER.get();
        if (p == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "请先登录");
        }
        return p;
    }

    /** 公开接口（如登出）可能没有认证上下文，用此方法避免抛 401。 */
    public static Principal principalOrNull() {
        return HOLDER.get();
    }

    public static boolean isDevice() {
        Principal p = HOLDER.get();
        return p != null && p.isDevice();
    }

    public static String familyId() {
        Principal p = current();
        if (p.familyId() == null || p.familyId().isBlank()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NO_FAMILY", "当前账号还没有家庭");
        }
        return p.familyId();
    }

    public static String userId() {
        Principal p = current();
        if (p.userId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "该操作需要登录用户身份");
        }
        return p.userId();
    }

    public static String sessionId() {
        return current().sessionId();
    }

    public static String deviceId() {
        return current().deviceId();
    }
}
