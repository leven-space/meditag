package com.meditag.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;

/** 板状态变更入参（契约 §3.6）；openedAt 省略时服务端取当天。 */
public record PackStatusRequest(
        @NotBlank
        @Pattern(regexp = "sealed|opened|used_up", message = "status 仅支持 sealed|opened|used_up")
        String status,
        LocalDate openedAt
) {}
