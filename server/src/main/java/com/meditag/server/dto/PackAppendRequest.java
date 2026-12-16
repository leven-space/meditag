package com.meditag.server.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/** 追加实物板请求（再买同批时）。 */
public record PackAppendRequest(
        @NotBlank String medicineId,
        @NotEmpty @Valid List<PackRequest> packs
) {}
