package com.meditag.server.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/** 多板建档请求：1 Medicine + N Pack + N Tag，服务端一次事务落库。 */
public record RegisterMedicineRequest(
        @NotNull @Valid MedicineRequest medicine,
        @Valid List<PackRequest> packs
) {}
