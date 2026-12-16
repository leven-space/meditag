package com.meditag.server.service;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

class ExpiryStatusCalculatorTest {

    private final ExpiryStatusCalculator calc = new ExpiryStatusCalculator();
    private final LocalDate today = LocalDate.of(2026, 12, 16);

    @Test
    void expired_whenMonthEndBeforeToday() {
        assertEquals(ExpiryStatusCalculator.Status.EXPIRED,
                calc.calculate("2026-11", today));
    }

    @Test
    void expiring_whenWithin90Days() {
        // 2026-12 月末 = 12-31，距 12-16 为 15 天 → 临期
        assertEquals(ExpiryStatusCalculator.Status.EXPIRING,
                calc.calculate("2026-12", today));
    }

    @Test
    void valid_whenBeyond90Days() {
        assertEquals(ExpiryStatusCalculator.Status.VALID,
                calc.calculate("2027-06", today));
    }

    @Test
    void unknown_whenDateMissingOrMalformed() {
        assertEquals(ExpiryStatusCalculator.Status.UNKNOWN, calc.calculate(null, today));
        assertEquals(ExpiryStatusCalculator.Status.UNKNOWN, calc.calculate("bad-date", today));
    }

    @Test
    void parseMonthEnd_returnsLastDayOfMonth() {
        assertEquals(LocalDate.of(2027, 2, 28),
                calc.parseMonthEnd("2027-02").orElseThrow());
    }
}
