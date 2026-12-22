package com.meditag.domain.model

import java.time.LocalDate

/**
 * 全局语音助手感知到的当前页面（纯 Kotlin 枚举，name 供协议/日志，[label] 是给模型与老人看的中文名）。
 */
enum class AssistantPage(val label: String) {
    HOME("首页"),
    ENTRY("药品录入页"),
    RECOGNITION("碰一碰识别结果页"),
    INVENTORY("我的药箱页"),
    UNKNOWN("APP 当前页面"),
}

/**
 * 当前页面正在展示的焦点药品（助手回答「这个药……」类问题的唯一数据来源）。
 * 由 presentation 层按页面状态确定性组装；只含文本字段与说明书要点，不含照片字节/NFC 原始载荷。
 */
data class AssistantMedicineFocus(
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val traceCode: String? = null,
    /** 药板号，如 `1/3`。 */
    val boardLabel: String? = null,
    /** 已由领域规则算好的效期状态中文标签（供 UI 上下文 Chip 使用；提示词仍会按日期复算）。 */
    val statusLabel: String? = null,
    /** 说明书要点：key 取 [DrugInstruction.CONTENT_FIELDS]，value 为正文。 */
    val instructionSections: Map<String, String> = emptyMap(),
)

/** 药箱清单中一种药的摘要（按药组聚合后的只读视图）。 */
data class AssistantInventoryItem(
    val name: String,
    val spec: String? = null,
    val expiryDate: String? = null,
    val statusLabel: String? = null,
    val packCount: Int = 1,
    val boardCount: Int = 0,
)

/**
 * 每次提问时组装的最新页面上下文快照：当前页面 + 焦点药品 + 药箱库存 + 瞬时状态提示。
 * 不落盘、不上报，只用于当次大模型请求。
 */
data class AssistantPageContext(
    val page: AssistantPage = AssistantPage.UNKNOWN,
    val focus: AssistantMedicineFocus? = null,
    val inventoryTotal: Int = 0,
    val inventoryExpired: Int = 0,
    val inventoryExpiring: Int = 0,
    val inventoryValid: Int = 0,
    val inventoryUnknown: Int = 0,
    val inventoryItems: List<AssistantInventoryItem> = emptyList(),
    /** 页面瞬时状态，如「正在录制 360° 视频」「等待写入 NFC 标签」。 */
    val transientHint: String? = null,
    val today: LocalDate = LocalDate.now(),
)

/** 一轮问答历史（多轮追问时传给模型，最多保留最近 4 轮由仓储决定）。 */
data class AssistantExchange(
    val question: String,
    val answer: String,
)
