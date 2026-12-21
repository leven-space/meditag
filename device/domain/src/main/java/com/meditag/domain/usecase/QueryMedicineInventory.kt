package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Medicine
import com.meditag.domain.repository.MedicineRepository
import java.time.LocalDate

/** 药箱库存中的一条药品：档案 + 按统一口径计算的过期状态。 */
data class InventoryItem(
    val medicine: Medicine,
    val status: ExpiryStatus,
)

/** 药箱库存概览：总数与各状态数量，供首页与库存页一眼看清过期/临期风险。 */
data class InventorySummary(
    val total: Int = 0,
    val expired: Int = 0,
    val expiring: Int = 0,
    val valid: Int = 0,
    val unknown: Int = 0,
)

/** 药箱库存查询结果：已按紧急程度排序（过期 → 临期 → 正常 → 日期不明）。 */
data class MedicineInventory(
    val items: List<InventoryItem>,
    val summary: InventorySummary,
) {
    /** 按状态筛选（null 表示全部），保持排序不变。 */
    fun filter(status: ExpiryStatus?): List<InventoryItem> =
        if (status == null) items else items.filter { it.status == status }
}

/**
 * 药箱库存查询用例（纯 JVM，可单测）：
 * 读取全部药品档案 → 按统一过期口径计算状态 → 过期/临期置顶排序 → 汇总各状态数量。
 * 读取失败由仓储抛 MedicineRepositoryException，交由上层显示可读错误并重试。
 */
class QueryMedicineInventory(
    private val repository: MedicineRepository,
    private val calculateExpiry: CalculateExpiryStatus = CalculateExpiryStatus(),
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
) {
    suspend operator fun invoke(today: LocalDate = todayProvider()): MedicineInventory {
        val items = repository.listMedicines().map { medicine ->
            InventoryItem(medicine = medicine, status = calculateExpiry(medicine.expiryDate, today))
        }
        val sorted = items.sortedWith(
            compareBy<InventoryItem> { statusPriority(it.status) }
                .thenBy { calculateExpiry.parseExpiryDate(it.medicine.expiryDate) ?: LocalDate.MAX }
                .thenBy { it.medicine.name },
        )
        val summary = InventorySummary(
            total = sorted.size,
            expired = sorted.count { it.status == ExpiryStatus.EXPIRED },
            expiring = sorted.count { it.status == ExpiryStatus.EXPIRING },
            valid = sorted.count { it.status == ExpiryStatus.VALID },
            unknown = sorted.count { it.status == ExpiryStatus.UNKNOWN },
        )
        return MedicineInventory(items = sorted, summary = summary)
    }

    private fun statusPriority(status: ExpiryStatus): Int = when (status) {
        ExpiryStatus.EXPIRED -> 0
        ExpiryStatus.EXPIRING -> 1
        ExpiryStatus.VALID -> 2
        ExpiryStatus.UNKNOWN -> 3
    }
}
