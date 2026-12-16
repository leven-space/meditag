package com.meditag.server.dto;

import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.MedicinePack;
import java.time.Instant;
import java.util.List;

/** 库存列表项：批次信息 + 板数统计 + 过期状态。 */
public record MedicineSummary(
        String id,
        String name,
        String spec,
        String producer,
        String productionDate,
        String expiryDate,
        String batchNo,
        String traceCode,
        String photoUrl,
        String familyId,
        String memberId,
        String usageNote,
        String source,
        String identitySource,
        boolean needsTag,
        Instant createdAt,
        Instant updatedAt,
        long packCount,
        long openedPackCount,
        long usedUpPackCount,
        String resultStatus
) {
    public static MedicineSummary of(Medicine m, List<MedicinePack> packs, String resultStatus) {
        long opened = packs.stream().filter(p -> "opened".equals(p.getStatus())).count();
        long usedUp = packs.stream().filter(p -> "used_up".equals(p.getStatus())).count();
        return new MedicineSummary(
                m.getId(), m.getName(), m.getSpec(), m.getProducer(),
                m.getProductionDate(), m.getExpiryDate(), m.getBatchNo(), m.getTraceCode(),
                m.getPhotoUrl(), m.getFamilyId(), m.getMemberId(), m.getUsageNote(),
                m.getSource(), m.getIdentitySource(), m.isNeedsTag(),
                m.getCreatedAt(), m.getUpdatedAt(), packs.size(), opened, usedUp, resultStatus);
    }
}
