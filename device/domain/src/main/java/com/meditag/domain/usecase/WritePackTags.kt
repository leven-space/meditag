package com.meditag.domain.usecase

import com.meditag.domain.model.TagUid

/** 单块板的贴标签步骤：面向适老化大字引导。 */
data class PackTagWriteStep(
    val packIndex: Int,
    val totalPacks: Int,
    val title: String,
    val hint: String,
)

/** 校验失败原因：缺标签 / 编号非法 / 两块板贴了同一张标签。 */
enum class TagWriteFailure { MISSING, MALFORMED, DUPLICATE }

/** 单板校验结果。 */
data class TagWriteEntry(
    val packIndex: Int,
    val uid: String?,
    val failure: TagWriteFailure? = null,
)

/** 逐板校验汇总：全绿才允许提交建档。 */
data class TagWriteAudit(
    val entries: List<TagWriteEntry>,
) {
    val completedCount: Int get() = entries.count { it.uid != null && it.failure == null }
    val allWritten: Boolean get() = entries.all { it.uid != null }
    val allOk: Boolean get() = entries.all { it.failure == null }

    fun firstFailure(): TagWriteEntry? = entries.firstOrNull { it.failure != null }
}

/**
 * 多板贴标签的纯逻辑（不碰 Android NFC API，可单测）：
 * 生成逐板大字引导步骤，并把「已写的 UID 列表」校验成可提交状态（回读结果由 data 层保证）。
 */
class WritePackTags {

    /** 第 1..N 板的贴标签步骤；N 必须在 1..[MAX_PACKS] 之间。 */
    fun plan(packCount: Int): List<PackTagWriteStep> {
        require(packCount in 1..MAX_PACKS) { "板数只能是 1 到 $MAX_PACKS 板" }
        return (1..packCount).map { index ->
            PackTagWriteStep(
                packIndex = index,
                totalPacks = packCount,
                title = "第 $index 板（共 $packCount 板）",
                hint = if (index == packCount) {
                    "把第 $index 板的标签贴近手机背面，全部贴好后点「确认入库」"
                } else {
                    "把第 $index 板的标签贴近手机背面，听到提示音再贴下一板"
                },
            )
        }
    }

    /** 校验逐板 UID：缺标签、编号非法、重复贴同一张标签都不允许提交。 */
    fun audit(writtenUids: List<String?>): TagWriteAudit {
        val seen = mutableSetOf<String>()
        val entries = writtenUids.mapIndexed { index, rawUid ->
            val uid = TagUid.normalize(rawUid)
            val failure = when {
                uid == null -> TagWriteFailure.MISSING
                !TagUid.isValid(uid) -> TagWriteFailure.MALFORMED
                !seen.add(uid) -> TagWriteFailure.DUPLICATE
                else -> null
            }
            TagWriteEntry(packIndex = index + 1, uid = uid, failure = failure)
        }
        return TagWriteAudit(entries)
    }

    companion object {
        const val MAX_PACKS = 6
    }
}
