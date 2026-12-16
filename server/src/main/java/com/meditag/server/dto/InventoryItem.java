package com.meditag.server.dto;

import com.meditag.server.domain.Medicine;

/** 库存列表项：按批次展示，附「共 N 板」与过期状态（契约 §3.3）。 */
public record InventoryItem(
        Medicine medicine,
        long packCount,
        long remainingPackCount,
        String resultStatus
) {}
