package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;

/** 药品批次入参（DTO 与实体分离）。 */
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
        Boolean needsTag
) {}
