package com.meditag.domain.model

/** 药板：一板药一个 NFC 标签槽位；同一 UID 全局只属于一块板。 */
data class Board(
    val id: String,
    val index: Int,
    val nfcUid: String? = null,
) {
    val bound: Boolean get() = !nfcUid.isNullOrBlank()
}

/** 批次（一盒/一批实物药）：生产日期、有效期、追溯码、来源、创建时间、入库照片与药板列表。 */
data class Pack(
    val id: String,
    val drugId: String,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val traceCode: String? = null,
    val source: String = "manual",
    val createdAtEpochMs: Long = 0L,
    val photos: List<MedicinePhotoRef> = emptyList(),
    val boards: List<Board> = emptyList(),
) {
    val boundBoardCount: Int get() = boards.count { it.bound }

    fun board(boardId: String): Board? = boards.firstOrNull { it.id == boardId }

    /** 药板标签文案：`当前板/总板数`，如 `1/3`；药板不存在返回 null。 */
    fun boardLabel(boardId: String): String? {
        val target = board(boardId) ?: return null
        if (boards.isEmpty()) return null
        return "${target.index}/${boards.size}"
    }

    companion object {
        /** 单盒最多药板数（写标签前填写，默认 1 板）。 */
        const val MAX_BOARDS = 20
    }
}

/** 录入/编辑一盒时的输入字段（药组字段 + 批次字段）。 */
data class PackInput(
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val traceCode: String? = null,
    val source: String = "manual",
)

/** 建档/更新结果：所属药组 + 批次（含内嵌药板与照片元数据）。 */
data class RegisteredPack(
    val drug: Drug,
    val pack: Pack,
)

/** 标签 UID 定位结果：药板 → 批次 → 药组。 */
data class TaggedMedicine(
    val drug: Drug,
    val pack: Pack,
    val board: Board,
)

/** 本机药品库快照：药组 + 批次（含内嵌药板与照片元数据）。 */
data class MedicineLibrary(
    val drugs: List<Drug> = emptyList(),
    val packs: List<Pack> = emptyList(),
) {
    fun drugOf(pack: Pack): Drug? = drugs.firstOrNull { it.id == pack.drugId }

    fun packsOf(drugId: String): List<Pack> = packs.filter { it.drugId == drugId }
}
