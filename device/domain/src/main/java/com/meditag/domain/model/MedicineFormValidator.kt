package com.meditag.domain.model

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * 药品表单统一校验（纯 JVM 可单测）：入库与编辑共用，避免只校验药名导致错误日期落库成 UNKNOWN。
 * 日期接受 `yyyy-MM`（有效期至月底）或 `yyyy-MM-dd`；两者都有时有效期不得早于生产日期。
 */
object MedicineFormValidator {

    private val DATE_PATTERN = Regex("""^\d{4}-(0[1-9]|1[0-2])(-(0[1-9]|[12]\d|3[01]))?$""")

    /** 校验通过返回 null；否则返回面向老人的可读错误文案。 */
    fun validate(name: String, productionDate: String?, expiryDate: String?): String? {
        if (name.trim().isEmpty()) return "药品名称不能为空，请重新录入"
        val production = productionDate?.trim().orEmpty()
        if (production.isNotEmpty() && parseDate(production) == null) {
            return "生产日期格式应为 2025-03 或 2025-03-15"
        }
        val expiry = expiryDate?.trim().orEmpty()
        if (expiry.isNotEmpty() && parseDate(expiry) == null) {
            return "有效期格式应为 2027-03 或 2027-03-15"
        }
        val productionDay = parseDate(production)
        val expiryDay = parseDate(expiry)
        if (productionDay != null && expiryDay != null && expiryDay.isBefore(productionDay)) {
            return "有效期不能早于生产日期"
        }
        return null
    }

    private fun parseDate(raw: String): LocalDate? {
        if (raw.isEmpty() || !DATE_PATTERN.matches(raw)) return null
        val normalized = if (raw.length == 7) "$raw-01" else raw
        return try {
            LocalDate.parse(normalized)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
