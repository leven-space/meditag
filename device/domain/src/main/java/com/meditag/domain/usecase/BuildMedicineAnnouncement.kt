package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus

/**
 * 碰一碰播报文案用例（纯 JVM，可单测）：把药名 + 有效期 + 过期状态拼成一句适合朗读的中文。
 * 只做文案不发声：合成由 [com.meditag.domain.repository.SpeechRepository] 负责，播放由设备侧播放器负责。
 */
class BuildMedicineAnnouncement {

    operator fun invoke(name: String, expiryDate: String?, status: ExpiryStatus): String {
        val title = name.trim().ifBlank { "这种药" }
        val spoken = spokenDate(expiryDate)
        val datePart = if (spoken == null) "有效期不清楚" else "有效期到 $spoken"
        return when (status) {
            ExpiryStatus.VALID -> "$title，$datePart，可以放心使用。"
            ExpiryStatus.EXPIRING -> "$title，$datePart，快到期了，请优先使用。"
            ExpiryStatus.EXPIRED -> "$title，$datePart，已经过期，请勿服用。"
            ExpiryStatus.UNKNOWN -> "$title，有效期不清楚，请家人核对。"
        }
    }

    /** 日期转口语：2027-03 → 2027 年 3 月；2027-03-15 → 2027 年 3 月 15 日；无法解析时原样读，缺失返回 null。 */
    private fun spokenDate(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) {
            return null
        }
        val numbers = value.split('-', '/', '.', '年', '月', '日')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.toIntOrNull() ?: return value }
        return when (numbers.size) {
            1 -> "${numbers[0]} 年"
            2 -> "${numbers[0]} 年 ${numbers[1]} 月"
            else -> "${numbers[0]} 年 ${numbers[1]} 月 ${numbers[2]} 日"
        }
    }
}
