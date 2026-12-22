package com.meditag.domain.assistant

/** 助手可代为跳转的 APP 顶层页面（与 app 层 MainActivity 的 Screen 枚举一一对应）。 */
enum class AssistantDestination {
    HOME,
    ENTRY,
    RECOGNITION,
    INVENTORY,
}

/**
 * 确定性中文语音导航路由（纯 JVM，可单测）。
 *
 * 设计原则（老人口语 + 防误触）：
 * - 导航句必须是「祈使/动作意图」：要么含明确动作动词（打开/去/回到/要……）且目的地关键词出现在其后短窗口内，
 *   要么是「碰一碰/扫一扫」这类本身即操作的强动作短语；
 * - 只要含疑问标记（吗/呢/怎么/如何/什么/哪些/？等）一律视为提问，不做跳转，
 *   例如「药箱里有过期药吗」「怎么录入药品」必须留给大模型回答；
 * - 不做模糊语义猜测：普通用药问题（含「药」字但无导航结构）返回 null。
 */
object AssistantIntentRouter {

    /** 动作动词按长到短排列，避免「回到」被单字规则抢先；匹配时要求动词位于目的地关键词之前。 */
    private val ACTION_VERBS = listOf(
        "打开一下", "打开", "开启", "进到", "进入", "进去", "去到", "去一下", "去",
        "跳转到", "跳转", "切换到", "切到", "回到", "返回", "回去", "回",
        "查看一下", "查看", "看一下", "看下", "看看", "要去", "想去", "要", "想",
    )

    /** 动词与目的地关键词之间允许的最大间隔字数（覆盖「去看看我的药箱」这类口语）。 */
    private const val VERB_KEYWORD_GAP = 6

    private val QUESTION_MARKERS = listOf(
        "？", "?", "吗", "呢", "怎么", "怎样", "如何", "为什么", "什么", "哪些", "多少", "几",
    )

    private val DESTINATION_KEYWORDS: Map<AssistantDestination, List<String>> = linkedMapOf(
        AssistantDestination.HOME to listOf("首页", "主页", "主屏幕", "桌面", "回家"),
        AssistantDestination.ENTRY to listOf(
            "录入药品", "录入新药", "录入", "登记药品", "登记新药", "登记",
            "入库", "添加药品", "添加新药", "添加药", "新增药品", "新增药", "拍照录药", "录药",
        ),
        AssistantDestination.RECOGNITION to listOf(
            "碰一碰识别", "碰一下识别", "碰一碰", "碰一下", "碰标签",
            "扫码识别", "扫描识别", "扫一扫", "扫码", "识别药品", "识别药",
        ),
        AssistantDestination.INVENTORY to listOf(
            "我的药箱", "药箱", "药柜", "库存", "家里的药", "我的药品",
        ),
    )

    /** 本身即完整操作、无需动作动词的强短语（仅在非疑问句中生效）。 */
    private val STANDALONE_ACTIONS: List<Pair<Regex, AssistantDestination>> = listOf(
        Regex("碰一碰|碰一下|碰标签") to AssistantDestination.RECOGNITION,
        Regex("扫一扫|扫个码|扫码(?:识别)?|扫描识别") to AssistantDestination.RECOGNITION,
        Regex("回家") to AssistantDestination.HOME,
    )

    fun route(rawText: String?): AssistantDestination? {
        val text = rawText?.trim().orEmpty()
        if (text.isEmpty()) return null
        // 疑问句一律交给问答链路，避免「药箱里有过期药吗」被误当成跳转。
        if (QUESTION_MARKERS.any { text.contains(it) }) return null

        // 1) 动作动词 + 目的地关键词（动词在前、短窗口内）。
        for ((destination, keywords) in DESTINATION_KEYWORDS) {
            if (matchesVerbThenKeyword(text, keywords)) return destination
        }
        // 2) 强操作短语独立成句（如「碰一碰」「扫一扫」）。
        for ((regex, destination) in STANDALONE_ACTIONS) {
            if (regex.containsMatchIn(text)) return destination
        }
        return null
    }

    private fun matchesVerbThenKeyword(text: String, keywords: List<String>): Boolean {
        for (verb in ACTION_VERBS) {
            var from = 0
            while (true) {
                val verbIndex = text.indexOf(verb, from)
                if (verbIndex < 0) break
                val windowStart = verbIndex + verb.length
                val windowEnd = minOf(text.length, windowStart + VERB_KEYWORD_GAP + maxKeywordLength(keywords))
                val window = text.substring(windowStart, windowEnd)
                if (keywords.any { keyword ->
                        val idx = window.indexOf(keyword)
                        idx >= 0 && idx <= VERB_KEYWORD_GAP
                    }
                ) {
                    return true
                }
                from = verbIndex + verb.length
            }
        }
        return false
    }

    private fun maxKeywordLength(keywords: List<String>): Int = keywords.maxOfOrNull { it.length } ?: 0
}
