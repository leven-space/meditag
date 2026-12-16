package com.meditag.server.dto;

import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.MedicinePack;

/** 碰一碰核心响应：UID → Pack → Medicine 详情 + 过期判断一次返回。 */
public record ResolveResponse(
        String uid,
        MedicinePack pack,
        Medicine medicine,
        String resultStatus
) {}
