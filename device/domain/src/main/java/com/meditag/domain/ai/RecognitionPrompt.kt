package com.meditag.domain.ai

import java.time.LocalDate

/**
 * 药盒识别提示词（纯 JVM，可单测）。
 *
 * v3 相对后台 v2 的优化：
 * - 逐字段 {value, confidence}，低置信字段由 RecognizeMedicine 单独丢弃；
 * - 按实际采集面标注每张照片，缺面自动跳过；
 * - 日期口径细化：有效期至/失效日期 → expiryDate，禁止用生产日期 + 有效期月数推算；
 * - 药名只取包装上的通用名；追溯码只取条码/追溯码本身，不得用批准文号/批号冒充；
 * - 置信度分层校准（清晰印刷 ≥0.8、推断 0.5~0.8、整体模糊 ≤0.3）；
 * - 无照片只有包装码时追加「仅凭包装码作答」子句，不确定必须 null/0。
 */
object RecognitionPrompt {

    /** 提示词版本号：改动提示词时必须同步升级，便于日志与响应追溯。 */
    const val VERSION = "v3"

    fun build(
        faces: List<String> = emptyList(),
        codes: List<String> = emptyList(),
        today: LocalDate = LocalDate.now(),
    ): String {
        val cleanFaces = faces.map { it.trim() }.filter { it.isNotEmpty() }
        val cleanCodes = codes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return buildString {
            append(CORE_TEMPLATE.replace(TODAY_TOKEN, today.toString()))
            if (cleanFaces.isEmpty()) {
                append("\n\n本次没有照片，只提供了下方包装码文本。仅根据包装码本身能确定的信息作答：")
                append("能确定药品时给出字段并给校准后的置信度（有把握 ≥0.8）；不能确定的一律 value=null、confidence=0，")
                append("严禁编造；traceCode 必须原样填回该包装码。")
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
你是家庭药箱的药品包装识别助手。请根据用户上传的药盒照片（按拍摄顺序，1~6 张，对应药盒不同面，可能缺面）和/或包装码文本，提取药品信息。

只输出一个 JSON 对象，不要输出解释、Markdown 或代码块，结构固定为：
{"name":{"value":"药品通用名","confidence":0.0},"productionDate":{"value":"YYYY-MM","confidence":0.0},"expiryDate":{"value":"YYYY-MM","confidence":0.0},"traceCode":{"value":"追溯码或条形码","confidence":0.0}}

规则：
1. 每个字段独立给出 value 与 confidence（0 到 1 的小数）。看不清、被遮挡或包装上没有该信息时，value 填 null、confidence 填 0，绝不猜测或编造。
2. name 只填包装上印的药品通用名（如"阿托伐他汀钙片"），不要拼上规格、厂家或批准文号；不要根据药名常识补全任何字段。
3. 日期一律输出 YYYY-MM（包装精确到日时可输出 YYYY-MM-DD）。"有效期至 / 失效日期 / 有效期"对应 expiryDate；"生产日期"对应 productionDate。例如"有效期至 2027 年 3 月"输出 2027-03。
4. 只写"有效期 24 个月"等相对时长、没有印出具体到期日期时，expiryDate 填 null、confidence 填 0；绝不用生产日期加月数自行推算到期日。
5. traceCode 只提取条形码、二维码或药品追溯码本身（如 69 开头的商品条码、20 位追溯码），不要把批准文号、批号、生产许可证号当作 traceCode。
6. 综合全部照片合并判断：同一字段出现在多面时取最清晰的一处；某面模糊时用其他面的清晰内容补全，不要遗漏条形码/追溯码。
7. 置信度校准：局部清晰可辨的印刷文字给 0.8 以上；需要跨面推断的给 0.5~0.8；照片整体模糊、反光严重或根本没有药品标签时，所有字段 confidence 不得超过 0.3。
8. 今天是 {today}（仅用于理解"有效期至今年/明年"这类相对年份，仍无法确定时给 0 置信度）。
""".trimIndent()
}
