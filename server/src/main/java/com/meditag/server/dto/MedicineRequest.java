package com.meditag.server.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 上报/新建药品批次入参：1 Medicine + N Pack + N Tag 一次事务提交（契约 §3.1）。
 * 原先的 nfcUid 已移除，UID 下移到每个 pack 的 tagUid。
 */
public record MedicineRequest(
        @NotBlank String id,
        @NotBlank String name,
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
        Boolean needsTag,
        @Valid List<PackRequest> packs
) {

    /** 单块实物板 + 其标签 UID（tagUid 可空：先建板后补标签）。 */
    public record PackRequest(
            @NotBlank String id,
            @NotNull @Min(1) Integer packIndex,
            String tagUid,
            String writeStatus
    ) {}
}
