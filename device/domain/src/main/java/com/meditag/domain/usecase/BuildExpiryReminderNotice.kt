package com.meditag.domain.usecase

/**
 * 生成过期/临期本地通知文案（纯 JVM 可单测）：
 * 没有风险药品返回 null（不打扰）；有风险时明确数量，点开进入「我的药箱」。
 */
class BuildExpiryReminderNotice {

    operator fun invoke(summary: InventorySummary): String? = when {
        summary.expired > 0 && summary.expiring > 0 ->
            "有 ${summary.expired} 种药已过期，${summary.expiring} 种快到期，请及时清理和服用"

        summary.expired > 0 -> "有 ${summary.expired} 种药已过期，请勿服用，点开查看"
        summary.expiring > 0 -> "有 ${summary.expiring} 种药快到期，请优先使用，点开查看"
        else -> null
    }
}
