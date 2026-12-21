package com.meditag.domain.model

/**
 * 药品说明书要点（实时查询得到，只展示不落库、不写入 NFC 标签）。
 *
 * [confidence] 是模型对「药品识别 + 说明书要点」的整体自报把握度，低于阈值时界面必须额外提醒核对；
 * [source] 标明来源类别，目前单机模式只有 `ai_generated`（大模型整理，非官方说明书）。
 */
data class DrugInstruction(
    val name: String? = null,
    val genericName: String? = null,
    val spec: String? = null,
    val manufacturer: String? = null,
    val approvalNumber: String? = null,
    val indications: String? = null,
    val usage: String? = null,
    val adverseReactions: String? = null,
    val contraindications: String? = null,
    val precautions: String? = null,
    val storage: String? = null,
    val confidence: Float = 0f,
    val source: String = SOURCE_AI_GENERATED,
) {
    /** 没有任何可展示的要点：视为「没查到」，不应弹空面板。 */
    fun hasContent(): Boolean = CONTENT_FIELDS.any { getter(it).isNullOrBlank().not() }

    fun field(key: String): String? = if (key in CONTENT_FIELDS) getter(key) else null

    private fun getter(key: String): String? = when (key) {
        "name" -> name
        "genericName" -> genericName
        "spec" -> spec
        "manufacturer" -> manufacturer
        "approvalNumber" -> approvalNumber
        "indications" -> indications
        "usage" -> usage
        "adverseReactions" -> adverseReactions
        "contraindications" -> contraindications
        "precautions" -> precautions
        "storage" -> storage
        else -> null
    }

    companion object {
        const val SOURCE_AI_GENERATED = "ai_generated"

        /** 展示字段白名单与顺序（presentation 按此顺序渲染分区，领域层不写 UI 文案）。 */
        val CONTENT_FIELDS: List<String> = listOf(
            "name", "genericName", "spec", "manufacturer", "approvalNumber",
            "indications", "usage", "adverseReactions", "contraindications", "precautions", "storage",
        )
    }
}
