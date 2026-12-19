package com.meditag.domain.model

/**
 * 实物板：一个批次下的第 N 板。碰任一板的标签都能播报同一药名/效期 + 该板序号。
 * 纯 Kotlin，契约见 docs/contracts/api.md §1.2。
 */
data class MedicinePack(
    val id: String,
    val medicineId: String,
    /** 第几板，1..N，同一药内唯一。 */
    val packIndex: Int,
    /** 开封日期 yyyy-MM-dd；null = 未开封。 */
    val openedAt: String? = null,
    val status: PackStatus = PackStatus.SEALED,
) {
    init {
        require(packIndex >= 1) { "板序号必须从 1 开始" }
    }
}

/** 实物板状态。 */
enum class PackStatus(val wire: String) {
    SEALED("sealed"),
    OPENED("opened"),
    USED_UP("used_up"),
    ;

    companion object {
        fun fromWire(value: String?): PackStatus = entries.firstOrNull { it.wire == value } ?: SEALED
    }
}
