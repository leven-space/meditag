package com.meditag.server.dto;

import com.meditag.server.domain.Medicine;
import java.util.List;

/** 药品批次详情：含其所有实物板与标签（契约 §3.1 / §3.2）。 */
public record MedicineDetailResponse(Medicine medicine, List<PackWithTag> packs) {}
