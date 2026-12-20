package com.meditag.server.auth;

import java.util.Set;

/**
 * 设备令牌接口白名单：设备只能查询和录入（产生数据），
 * 不能编辑/删除已有档案，也不能管理家庭与设备。
 */
public final class DeviceAccessPolicy {

    private static final Set<String> ALLOWED = Set.of(
            "GET /api/v1/resolve",
            "GET /api/v1/speech",
            "POST /api/v1/medicines",
            "POST /api/v1/packs",
            "POST /api/v1/tags/bind",
            "POST /api/v1/recognitions",
            "POST /api/v1/device-logs",
            "POST /api/v1/ai/recognize",
            "POST /api/v1/tags/backfill",
            "GET /api/v1/drug-lookup"
    );

    private DeviceAccessPolicy() {
    }

    public static boolean allowed(String method, String path) {
        return ALLOWED.contains(method.toUpperCase() + " " + path);
    }
}
