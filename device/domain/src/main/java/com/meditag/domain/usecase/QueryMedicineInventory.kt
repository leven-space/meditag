package com.meditag.domain.usecase

import com.meditag.domain.model.Drug
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Pack
import com.meditag.domain.repository.MedicineRepository
import java.time.LocalDate

/** 药箱中的一盒（批次）+ 按统一口径计算的过期状态。 */
data class InventoryPackItem(
    val pack: Pack,
    val status: ExpiryStatus,
)

/** 药箱库存中的一个药组：同一药的若干盒，按紧急程度排序（最紧急的在最前）。 */
data class InventoryGroupItem(
    val drug: Drug,
    val packs: List<InventoryPackItem>,
) {
    /** 组内最紧急的一盒（已按状态与有效期排序）。 */
    val primary: InventoryPackItem get() = packs.first()

    /** 药组状态取组内最紧急一盒的状态。 */
    val status: ExpiryStatus get() = primary.status

    /** 最紧急效期。 */
    val mostUrgentExpiryDate: String? get() = primary.pack.expiryDate

    val packCount: Int get() = packs.size

    val boardCount: Int get() = packs.sumOf { it.pack.boards.size }

    val boundBoardCount: Int get() = packs.sumOf { it.pack.boundBoardCount }
}

/** 药箱库存概览：按药组计数，供首页与库存页一眼看清过期/临期风险。 */
data class InventorySummary(
    val total: Int = 0,
    val expired: Int = 0,
    val expiring: Int = 0,
    val valid: Int = 0,
    val unknown: Int = 0,
)

/** 药箱库存查询结果：药组已按紧急程度排序（过期 → 临期 → 正常 → 日期不明）。 */
data class MedicineInventory(
    val items: List<InventoryGroupItem>,
    val summary: InventorySummary,
) {
    /** 按药组状态筛选（null 表示全部），保持排序不变。 */
    fun filter(status: ExpiryStatus?): List<InventoryGroupItem> =
        if (status == null) items else items.filter { it.status == status }
}

/**
 * 药箱库存查询用例（纯 JVM，可单测）：
 * 读取全部药组与批次 → 每盒按统一过期口径计算状态 → 按药组聚合、组内最紧急置顶 →
 * 药组状态取最紧急一盒 → 组间按紧急程度排序 → 按药组汇总各状态数量。
 */
class QueryMedicineInventory(
    private val repository: MedicineRepository,
    private val calculateExpiry: CalculateExpiryStatus = CalculateExpiryStatus(),
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
) {
    suspend operator fun invoke(today: LocalDate = todayProvider()): MedicineInventory {
        val library = repository.loadLibrary()
        val groups = library.drugs.mapNotNull { drug ->
            val packs = library.packs
                .filter { it.drugId == drug.id }
                .map { pack -> InventoryPackItem(pack, calculateExpiry(pack.expiryDate, today)) }
            if (packs.isEmpty()) {
                null
            } else {
                val sortedPacks = packs.sortedWith(
                    compareBy<InventoryPackItem> { statusPriority(it.status) }
                        .thenBy { calculateExpiry.parseExpiryDate(it.pack.expiryDate) ?: LocalDate.MAX }
                        .thenBy { it.pack.createdAtEpochMs },
                )
                InventoryGroupItem(drug = drug, packs = sortedPacks)
            }
        }
        val sortedGroups = groups.sortedWith(
            compareBy<InventoryGroupItem> { statusPriority(it.status) }
                .thenBy {
                    calculateExpiry.parseExpiryDate(it.mostUrgentExpiryDate) ?: LocalDate.MAX
                }
                .thenBy { it.drug.name },
        )
        val summary = InventorySummary(
            total = sortedGroups.size,
            expired = sortedGroups.count { it.status == ExpiryStatus.EXPIRED },
            expiring = sortedGroups.count { it.status == ExpiryStatus.EXPIRING },
            valid = sortedGroups.count { it.status == ExpiryStatus.VALID },
            unknown = sortedGroups.count { it.status == ExpiryStatus.UNKNOWN },
        )
        return MedicineInventory(items = sortedGroups, summary = summary)
    }

    private fun statusPriority(status: ExpiryStatus): Int = when (status) {
        ExpiryStatus.EXPIRED -> 0
        ExpiryStatus.EXPIRING -> 1
        ExpiryStatus.VALID -> 2
        ExpiryStatus.UNKNOWN -> 3
    }
}
