package com.meditag.domain.ai

import java.time.LocalDate

/**
 * 药品说明书要点查询提示词（纯 JVM，可单测）。
 *
 * 与识别提示词分开：识别只抽包装上的 4 个字段，本提示词整理说明书要点与注意事项。
 * 安全红线：不确定的一律留空，绝不编造批准文号/厂家/剂量；只做信息整理，不给诊断或用药建议。
 */
object DrugInstructionPrompt {

    const val VERSION = "v1"

    fun build(
        name: String? = null,
        code: String? = null,
        today: LocalDate = LocalDate.now(),
    ): String = buildString {
        append(CORE_TEMPLATE.replace(TODAY_TOKEN, today.toString()))
        append("\n\n【本次已知信息】")
        append("\n药品名称：").append(name?.trim()?.take(MAX_NAME_LENGTH)?.ifEmpty { "（未提供）" } ?: "（未提供）")
        append("\n包装码/追溯码：").append(code?.trim()?.take(MAX_CODE_LENGTH)?.ifEmpty { "（未提供）" } ?: "（未提供）")
        append("\n提示：包装码本身通常不含药名与说明书；只提供码且无法确定药品时，全部字段留空、confidence=0。")
    }

    private const val TODAY_TOKEN = "{today}"
    private const val MAX_NAME_LENGTH = 120
    private const val MAX_CODE_LENGTH = 64

    private val CORE_TEMPLATE = """
你是家庭药箱的药品说明书信息整理助手。根据给定的药品名称与/或包装码，整理该药常见的说明书要点，供老人核对参考。

只输出一个 JSON 对象，不要输出解释、Markdown 或代码块，键固定为：
{"name":"","genericName":"","spec":"","manufacturer":"","approvalNumber":"","indications":"","usage":"","adverseReactions":"","contraindications":"","precautions":"","storage":"","confidence":0.0}

规则：
1. 除 confidence 外所有值都是字符串；不确定、不同厂家/规格不一致、或仅凭包装码无法确定时填 ""（空字符串），绝不编造。
2. name 填药品通用名；genericName 与 name 重复时可留空。spec 为常见规格，不同规格很多时留空，不要挑一个当唯一答案。
3. approvalNumber（批准文号）与 manufacturer（生产厂家）与具体产品绑定，无法从已知信息确定时必须留空。
4. indications（适应症）、usage（用法用量）、adverseReactions（不良反应）、contraindications（禁忌）、precautions（注意事项）、storage（贮藏）用简体中文短句概述常见说明书要点；每项不超过 300 字。
5. usage 只作概述（如"口服，遵医嘱或按说明书服用"），不要给具体剂量数字；不要给诊断结论、用药建议或"可以放心吃"之类的判断。
6. confidence 为 0 到 1 的小数，表示你对该药识别与要点准确性的整体把握：只给一个包装码、无法确定药品时必须 0；仅凭药名推断且不同产品差异大时不超过 0.6；有把握时 0.8 以上。
7. 今天是 {today}；本次不联网、不查询官方说明书数据库，输出会被标注为"AI 整理，非官方说明书"。
""".trimIndent()
}
