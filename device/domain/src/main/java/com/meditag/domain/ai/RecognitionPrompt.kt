package com.meditag.domain.ai

import java.time.LocalDate

/**
 * 药盒识别提示词（纯 JVM，可单测）。
 *
 * v5（2026-12-21）：在 v4 视频抽帧识别基础上，为每个字段增加 `frame` 证据画面序号（从 1 开始），
 * 用于结果页「AI 标注」说明该信息来自哪一关键帧；其余沿用 v3/v4：
 * - 逐字段 {value, confidence, frame}、日期口径、通用名/追溯码约束、置信度校准、包装码模式；
 * - 视频抽帧时明确说明图片来自缓慢 360° 旋转视频、按时间顺序抽取，要求跨帧综合取最清晰处。
 */
object RecognitionPrompt {

    /** 提示词版本号：改动提示词时必须同步升级，便于日志与响应追溯。 */
    const val VERSION = "v5"

    fun build(
        faces: List<String> = emptyList(),
        codes: List<String> = emptyList(),
        today: LocalDate = LocalDate.now(),
        fromVideo: Boolean = false,
    ): String {
        val cleanFaces = faces.map { it.trim() }.filter { it.isNotEmpty() }
        val cleanCodes = codes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return buildString {
            append(CORE_TEMPLATE.replace(TODAY_TOKEN, today.toString()))
            if (cleanFaces.isEmpty()) {
                append("\n\n本次没有照片，只提供了下方包装码文本。仅根据包装码本身能确定的信息作答：")
                append("能确定药品时给出字段并给校准后的置信度（有把握 ≥0.8）；不能确定的一律 value=null、confidence=0，")
                append("所有字段 frame 一律填 null；严禁编造；traceCode 必须原样填回该包装码。")
            } else if (fromVideo) {
                append("\n\n【视频抽帧说明】")
                append("\n本次图片来自一段药盒 360° 旋转引导视频，按时间顺序抽取（含正面停留、旋转过程、背面停留）。")
                append("它们拍的是同一个药盒的不同角度，请综合所有帧判断，同一字段取最清晰的一帧。")
                append("\n【视频抽帧顺序】")
                cleanFaces.forEachIndexed { index, label ->
                    append("\n第").append(index + 1).append("帧：").append(label)
                }
            } else {
                append("\n\n【照片顺序】")
                cleanFaces.forEachIndexed { index, face ->
                    append("\n第").append(index + 1).append("张：").append(face)
                }
            }
            if (cleanCodes.isNotEmpty()) {
                append("\n\n【包装码数据（设备端扫码得到，可信）】")
                cleanCodes.forEach { append("\n").append(it) }
            }
        }
    }

    private const val TODAY_TOKEN = "{today}"

    private val CORE_TEMPLATE = """
你是家庭药箱的药品包装识别助手。请根据用户上传的药盒照片或视频抽帧（按时间顺序，1~6 张，可能对应药盒不同面或同一面不同角度）和/或包装码文本，提取药品信息。

只输出一个 JSON 对象，不要输出解释、Markdown 或代码块，结构固定为：
{"name":{"value":"药品通用名","confidence":0.0,"frame":1},"productionDate":{"value":"YYYY-MM","confidence":0.0,"frame":1},"expiryDate":{"value":"YYYY-MM","confidence":0.0,"frame":1},"traceCode":{"value":"追溯码或条形码","confidence":0.0,"frame":1}}

规则：
1. 每个字段独立给出 value、confidence 与 frame。confidence 是 0 到 1 的小数；frame 是支持该字段最清晰画面的序号（从 1 开始，对应下方【视频抽帧顺序】或【照片顺序】的编号），没有图片或无法确定时填 null。看不清、被遮挡或包装上没有该信息时，value 填 null、confidence 填 0、frame 填 null，绝不猜测或编造。
2. name 只填包装上印的药品通用名（如"阿托伐他汀钙片"），不要拼上规格、厂家或批准文号；不要根据药名常识补全任何字段。
3. 日期一律输出 YYYY-MM（包装精确到日时可输出 YYYY-MM-DD）。"有效期至 / 失效日期 / 有效期"对应 expiryDate；"生产日期"对应 productionDate。例如"有效期至 2027 年 3 月"输出 2027-03。
4. 只写"有效期 24 个月"等相对时长、没有印出具体到期日期时，expiryDate 填 null、confidence 填 0、frame 填 null；绝不用生产日期加月数自行推算到期日。
5. traceCode 只提取条形码、二维码或药品追溯码本身（如 69 开头的商品条码、20 位追溯码），不要把批准文号、批号、生产许可证号当作 traceCode。
6. 综合全部图片（照片或视频帧）合并判断：同一字段出现在多张图时取最清晰的一处，并把该图序号填入 frame；某张模糊时用其他图的清晰内容补全，不要遗漏条形码/追溯码。
7. 置信度校准：局部清晰可辨的印刷文字给 0.8 以上；需要跨面推断的给 0.5~0.8；照片整体模糊、反光严重或根本没有药品标签时，所有字段 confidence 不得超过 0.3。
8. 今天是 {today}（仅用于理解"有效期至今年/明年"这类相对年份，仍无法确定时给 0 置信度）。
""".trimIndent()
}
