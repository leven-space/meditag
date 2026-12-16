package com.meditag.server.service;

/** 标签 UID 归一化：去掉常见分隔符并统一大写，避免 04:A1 与 04a1 被当成两张标签。 */
public final class TagUid {

    private TagUid() {}

    /** 空/空白返回 null，表示「该板还没有标签」。 */
    public static String normalize(String raw) {
        if (raw == null) return null;
        String cleaned = raw.replaceAll("[:\\-\\s]", "").toUpperCase(java.util.Locale.ROOT);
        return cleaned.isEmpty() ? null : cleaned;
    }
}
