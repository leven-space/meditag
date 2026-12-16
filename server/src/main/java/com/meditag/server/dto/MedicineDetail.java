package com.meditag.server.dto;

import com.meditag.server.domain.Medicine;
import java.util.List;

/** 药品批次详情：批次 + 全部实物板（各带标签）。 */
public record MedicineDetail(
        Medicine medicine,
        List<PackWithTag> packs
) {}
