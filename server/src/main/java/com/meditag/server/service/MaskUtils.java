package com.meditag.server.service;

import com.meditag.server.config.ConfigKeys;

/** 敏感值脱敏：用于密钥展示、审计记录与日志，绝不返回明文。 */
public final class MaskUtils {

    private MaskUtils() {
    }

    public static String maskSecret(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() <= 8) {
            return "****";
        }
        return trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.length() != 11) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    public static String maskConfigValue(String key, String value) {
        if (ConfigKeys.SMS_FIXED_CODE.equals(key)) {
            return value == null || value.isBlank() ? "" : "******";
        }
        return value;
    }
}
