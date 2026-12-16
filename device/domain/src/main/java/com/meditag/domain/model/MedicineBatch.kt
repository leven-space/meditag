package com.meditag.domain.model

/**
 * 一次建档的完整结果：1 批次 + N 实物板 + N 标签（契约 §3.1 单事务）。
 * 云端返回后原样带回，供页面展示「共 N 板」与抽检。
 */
data class MedicineBatch(
    val medicine: Medicine,
    val packs: List<MedicinePack>,
    val tags: List<NfcTag>,
) {
    /** 碰任一板播报的都是同一药名/效期，这里按板序号取对应的标签 UID。 */
    fun tagUidOf(packIndex: Int): String? {
        val pack = packs.firstOrNull { it.packIndex == packIndex } ?: return null
        return tags.firstOrNull { it.packId == pack.id }?.uid
    }
}

/** 云端反查结果：标签 → 板 → 批次；过期判断由领域层统一口径计算，不采信传输层字符串。 */
data class ResolvedTag(
    val tag: NfcTag,
    val pack: MedicinePack,
    val medicine: Medicine,
    /** 该批次共几板（DoD「共 N 板」）。 */
    val packCount: Int,
)
