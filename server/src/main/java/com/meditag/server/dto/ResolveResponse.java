package com.meditag.server.dto;

import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.MedicinePack;
import com.meditag.server.domain.NfcTag;

/** 碰一碰反查结果：标签 → 板 → 药品批次 + 过期判断，一次返回（契约 §3.4）。 */
public record ResolveResponse(
        NfcTag tag,
        MedicinePack pack,
        Medicine medicine,
        String resultStatus,
        long packCount
) {}
