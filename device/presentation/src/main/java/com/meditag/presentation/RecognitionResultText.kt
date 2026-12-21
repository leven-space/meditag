package com.meditag.presentation

import com.meditag.domain.model.MedicineCandidate
import java.util.Locale

/**
 * 识别结果页的纯逻辑文案与标注映射（无 Android 依赖，可 JVM 单测）：
 * - 把每个识别字段映射到 AI 给出的证据画面序号（结果页「AI 标注」来源）；
 * - 生成顶部说明横幅与语音播报摘要（关键信息加粗 + 语音同步）。
 */
object RecognitionResultText {

    /** 结果页展示的一个字段：值 + 证据帧（1 开始）+ 证据帧可读说明。 */
    data class AnnotatedField(
        val key: String,
        val label: String,
        val value: String?,
        val frameIndex: Int?,
        val frameCaption: String?,
    ) {
        val recognized: Boolean get() = !value.isNullOrBlank()
    }

    /** 视频抽帧与相册照片共用结果页：有 label 或视频时间戳即视为视频关键帧。 */
    fun isVideoFrames(frames: List<EntryViewModel.CapturedPhoto>): Boolean =
        frames.any { it.label != null || it.capturedAtMs != null }

    fun fields(
        name: String,
        productionDate: String,
        expiryDate: String,
        traceCode: String?,
        candidate: MedicineCandidate?,
        frames: List<EntryViewModel.CapturedPhoto>,
    ): List<AnnotatedField> {
        fun field(key: String, label: String, raw: String?, frame: Int?): AnnotatedField {
            val value = raw?.trim()?.takeIf { it.isNotEmpty() }
            val validFrame = frame?.takeIf { value != null && frames.getOrNull(it - 1) != null }
            return AnnotatedField(
                key = key,
                label = label,
                value = value,
                frameIndex = validFrame,
                frameCaption = frameCaption(frames, validFrame),
            )
        }
        return listOf(
            field("name", "药品名称", name, candidate?.nameFrame),
            field("productionDate", "生产日期", productionDate, candidate?.productionDateFrame),
            field("expiryDate", "有效期至", expiryDate, candidate?.expiryDateFrame),
            field("traceCode", "追溯码", traceCode, candidate?.traceCodeFrame),
        )
    }

    /** 证据帧可读说明：视频帧带语义标签与秒数，相册照片只标第几张。 */
    fun frameCaption(frames: List<EntryViewModel.CapturedPhoto>, frameIndex: Int?): String? {
        val index = frameIndex ?: return null
        val frame = frames.getOrNull(index - 1) ?: return null
        val isVideo = frame.label != null || frame.capturedAtMs != null
        if (!isVideo) return "第 $index 张照片"
        return buildString {
            append("第 ").append(index).append(" 帧")
            frame.label?.trim()?.takeIf { it.isNotEmpty() }?.let { append(" · ").append(it) }
            frame.capturedAtMs?.let { append(" · ").append(formatSeconds(it)) }
        }
    }

    /** 结果页顶部横幅：明确告诉用户「AI 是根据视频关键帧标注的」。 */
    fun annotationBanner(frames: List<EntryViewModel.CapturedPhoto>): String = when {
        frames.isEmpty() -> "AI 已标注识别信息，关键信息已加粗"
        isVideoFrames(frames) -> "AI 已根据这段视频的 ${frames.size} 个关键帧标注，关键信息已加粗"
        else -> "AI 已根据 ${frames.size} 张识别照片标注，关键信息已加粗"
    }

    /** 字段下方的来源说明：有证据帧写具体帧，没有证据帧说明是综合判断。 */
    fun sourceNote(field: AnnotatedField, frames: List<EntryViewModel.CapturedPhoto>): String? {
        if (!field.recognized) return null
        field.frameCaption?.let { return "AI 标注：来自$it" }
        if (frames.isEmpty()) return null
        return if (isVideoFrames(frames)) {
            "AI 标注：根据视频关键帧综合判断"
        } else {
            "AI 标注：根据识别照片综合判断"
        }
    }

    /** 被任意字段引用为证据的帧序号集合（用于关键帧缩略图高亮「识别依据」）。 */
    fun referencedFrameIndexes(fields: List<AnnotatedField>): Set<Int> =
        fields.mapNotNull { it.frameIndex }.toSet()

    /** 进入结果页时的语音播报摘要：药名、生产日期、有效期（关键信息），并说明依据来源。 */
    fun spokenSummary(
        name: String,
        productionDate: String,
        expiryDate: String,
        frames: List<EntryViewModel.CapturedPhoto>,
    ): String {
        val source = when {
            frames.isEmpty() -> ""
            isVideoFrames(frames) -> "根据视频 ${frames.size} 个关键帧，"
            else -> "根据 ${frames.size} 张照片，"
        }
        val details = buildList {
            name.trim().takeIf { it.isNotEmpty() }?.let { add("药名：$it") }
            productionDate.trim().takeIf { it.isNotEmpty() }?.let { add("生产日期 ${speakableDate(it)}") }
            expiryDate.trim().takeIf { it.isNotEmpty() }?.let { add("有效期到 ${speakableDate(it)}") }
        }
        if (details.isEmpty()) return "识别完成。${source}请核对药品信息。"
        return "识别完成。$source${details.joinToString("，")}。请核对关键信息。"
    }

    /** 日期口语化：2027-03 → 2027 年 3 月；非法格式原样返回，不编造。 */
    fun speakableDate(raw: String): String {
        val text = raw.trim()
        val match = YEAR_MONTH.matchEntire(text) ?: return text
        val month = match.groupValues[2].toIntOrNull() ?: return text
        return "${match.groupValues[1]} 年 $month 月"
    }

    private fun formatSeconds(ms: Long): String =
        String.format(Locale.US, "%.1f 秒", ms / 1000.0)

    private val YEAR_MONTH = Regex("""^(\d{4})-(\d{1,2})(?:-\d{1,2})?$""")
}
