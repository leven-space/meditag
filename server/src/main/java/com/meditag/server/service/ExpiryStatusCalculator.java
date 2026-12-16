package com.meditag.server.service;

import org.springframework.stereotype.Component;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;

/**
 * 过期状态计算（纯逻辑，容易单测）。
 * 口径：有效期至取当月最后一天；失效期取当月第一天。解析失败返回 unknown，绝不含糊放行。
 */
@Component
public class ExpiryStatusCalculator {

    public enum Status { VALID, EXPIRING, EXPIRED, UNKNOWN }

    private static final DateTimeFormatter MONTH_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM", Locale.ROOT);

    /** 计算状态。expiryDate 支持 yyyy-MM / yyyy-MM-dd。 */
    public Status calculate(String expiryDate, LocalDate today) {
        LocalDate end = parseMonthEnd(expiryDate).orElse(null);
        if (end == null) return Status.UNKNOWN;
        long days = ChronoUnit.DAYS.between(today, end);
        if (days < 0) return Status.EXPIRED;
        if (days <= 90) return Status.EXPIRING;
        return Status.VALID;
    }

    /** 有效期至 yyyy-MM → 当月最后一天。 */
    public Optional<LocalDate> parseMonthEnd(String value) {
        if (value == null || value.isBlank()) return Optional.empty();
        try {
            if (value.length() == 7) {
                YearMonth ym = YearMonth.parse(value, MONTH_FMT);
                return Optional.of(ym.atEndOfMonth());
            }
            return Optional.of(LocalDate.parse(value));
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
