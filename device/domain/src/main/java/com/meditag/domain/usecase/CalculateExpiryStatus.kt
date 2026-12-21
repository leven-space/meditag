package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException

/**
 * 过期状态计算（纯逻辑，领域层，容易单测）。
 * 口径与后台 ExpiryStatusCalculator 一致：有效期至取当月末；解析失败 UNKNOWN，绝不放行。
 */
class CalculateExpiryStatus {
    operator fun invoke(expiryDate: String?, today: LocalDate = LocalDate.now()): ExpiryStatus {
        val end = parseExpiryDate(expiryDate) ?: return ExpiryStatus.UNKNOWN
        val days = java.time.temporal.ChronoUnit.DAYS.between(today, end)
        return when {
            days < 0 -> ExpiryStatus.EXPIRED
            days <= 90 -> ExpiryStatus.EXPIRING
            else -> ExpiryStatus.VALID
        }
    }

    /** 解析有效期至为具体日期（`YYYY-MM` 取月末）；缺失或格式非法返回 null。 */
    fun parseExpiryDate(expiryDate: String?): LocalDate? {
        if (expiryDate.isNullOrBlank()) return null
        return parseMonthEnd(expiryDate)
    }

    private fun parseMonthEnd(value: String): LocalDate? = try {
        if (value.length == 7) YearMonth.parse(value).atEndOfMonth()
        else LocalDate.parse(value)
    } catch (_: DateTimeParseException) {
        null
    }
}
