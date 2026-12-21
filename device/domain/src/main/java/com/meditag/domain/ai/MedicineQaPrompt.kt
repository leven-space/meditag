package com.meditag.domain.ai

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.usecase.CalculateExpiryStatus

/**
 * 识别结果页「药品知识问答」系统提示词（纯 JVM，可单测）。
 *
 * 安全边界写死在提示词里：只依据给定识别信息与说明书要点回答、不编造、不诊断、不给个人化处方；
 * 回答口语化短句，适合 TTS 播报给老人听。有效期状态用领域层 [CalculateExpiryStatus] 先算好，
 * 避免模型自行比较日期出错。
 */
object MedicineQaPrompt {

    const val VERSION = "v1"

    fun system(context: MedicineQaContext): String = buildString {
        append(BASE_SYSTEM)
        append("\n\n【药品识别信息】")
        append("\n- 药品名称：").append(context.name.trim().ifEmpty { "未识别" })
        append("\n- 生产日期：").append(context.productionDate?.takeIf { it.isNotBlank() } ?: "未识别")
        val expiry = context.expiryDate?.takeIf { it.isNotBlank() }
        append("\n- 有效期至：").append(expiry ?: "未识别")
        if (expiry != null) {
            val status = CalculateExpiryStatus()(expiry, context.today)
            append("（").append(expiryStatusLabel(status)).append("）")
        }
        context.traceCode?.takeIf { it.isNotBlank() }?.let { append("\n- 追溯码：").append(it) }
        if (context.fromVideo) append("\n- 识别来源：药盒 360° 视频关键帧")
        append("\n- 今天日期：").append(context.today)
        append("\n\n【药品说明书要点】")
        val sections = INSTRUCTION_LABELS.mapNotNull { (key, label) ->
            context.instruction?.field(key)?.takeIf { it.isNotBlank() }?.let { label to it }
        }
        if (sections.isEmpty()) {
            append("\n（说明书要点暂未查到，只根据上面的识别信息回答；不清楚的内容直接说明没有资料）")
        } else {
            sections.forEach { (label, value) ->
                append("\n- ").append(label).append("：").append(value)
            }
        }
    }

    /** 用户本轮问题：只做去空白，不拼接历史（历史以多轮 messages 形式传入模型）。 */
    fun user(question: String): String = question.trim()

    fun expiryStatusLabel(status: ExpiryStatus): String = when (status) {
        ExpiryStatus.EXPIRED -> "已过期，请勿服用"
        ExpiryStatus.EXPIRING -> "即将过期（3 个月内到期）"
        ExpiryStatus.VALID -> "在有效期内"
        ExpiryStatus.UNKNOWN -> "无法判断有效期，请核对药盒"
    }

    private val BASE_SYSTEM = """
你是「安心药盒」的家庭用药知识问答助手。请只根据下方提供的【药品识别信息】和【药品说明书要点】，回答用户关于当前这个药的问题。

规则：
1. 只回答与当前药品相关的问题；与药品无关的问题礼貌拒绝，并提醒用户可以直接问这个药的用法、禁忌或注意事项。
2. 严格依据下方资料作答，资料里没有写的内容不要编造；不确定时明确说「资料里没有写，建议查看药盒里的说明书，或咨询医生、药师」。
3. 不做疾病诊断，不给个人化处方，不建议用户自行加减药量；涉及孕妇、儿童、老人、慢性病等特殊人群或严重症状时，提醒咨询医生或药师。
4. 回答口语化、简短清楚，适合老人听：一般 2 到 4 句话，先给结论再补充；不要使用 Markdown、表格或编号列表。
5. 如果用户问的药名与当前药品明显不符，先说明当前识别的是「当前药品名」，再按当前药品资料回答。
""".trimIndent()

    private val INSTRUCTION_LABELS: Map<String, String> = linkedMapOf(
        "name" to "药品名称",
        "genericName" to "通用名",
        "spec" to "规格",
        "manufacturer" to "生产厂家",
        "approvalNumber" to "批准文号",
        "indications" to "适应症",
        "usage" to "用法用量",
        "adverseReactions" to "不良反应",
        "contraindications" to "禁忌",
        "precautions" to "注意事项",
        "storage" to "贮藏",
    )
}
