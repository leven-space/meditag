package com.meditag.domain.model

/**
 * 物理标签：以标签硬件 UID 为主键，只记录「这块标签贴在哪块板」。
 * 铁律：标签内只写 UID，不写业务数据（药名/效期一律云端实时反查）。
 */
data class NfcTag(
    /** 大写十六进制、无分隔符，见 [TagUid]。 */
    val uid: String,
    val packId: String,
    val writeStatus: TagWriteStatus = TagWriteStatus.OK,
    val writtenAt: String? = null,
    val createdAt: String? = null,
)

/** 标签写入结果；写失败也要上报，便于后台发现坏标签。 */
enum class TagWriteStatus(val wire: String) {
    OK("ok"),
    FAILED("failed"),
    ;

    companion object {
        fun fromWire(value: String?): TagWriteStatus =
            entries.firstOrNull { it.wire == value } ?: OK
    }
}
