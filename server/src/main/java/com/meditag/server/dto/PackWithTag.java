package com.meditag.server.dto;

import com.meditag.server.domain.MedicinePack;
import com.meditag.server.domain.NfcTag;
import java.time.Instant;

/** 实物板视图：板字段 + 其标签（未贴标签时 tag 为 null）。 */
public record PackWithTag(
        String id,
        String medicineId,
        Integer packIndex,
        Instant openedAt,
        String status,
        Instant createdAt,
        Instant updatedAt,
        NfcTag tag
) {
    public static PackWithTag of(MedicinePack pack, NfcTag tag) {
        return new PackWithTag(
                pack.getId(), pack.getMedicineId(), pack.getPackIndex(), pack.getOpenedAt(),
                pack.getStatus(), pack.getCreatedAt(), pack.getUpdatedAt(), tag);
    }
}
