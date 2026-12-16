package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;

/** 上报/新建药品入参。DTO 与实体分离。 */
public record MedicineRequest(
        @NotBlank String id,
        @NotBlank String name,
        String spec,
        String producer,
        String productionDate,
        String expiryDate,
        String traceCode,
        String photoUrl,
        String nfcUid,
        String familyId,
        String memberId,
        String usageNote,
        String source
) {}
