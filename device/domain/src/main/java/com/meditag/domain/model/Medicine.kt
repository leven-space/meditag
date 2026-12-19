package com.meditag.domain.model

/**
 * 药品批次（身份 + 效期）。药名/效期只在批次层存一份，多块实物板由 [MedicinePack] 关联。
 * 纯 Kotlin，不依赖 Android 框架。契约见 docs/contracts/api.md §1.1（v2 已移除 nfcUid，UID 下移到 [NfcTag]）。
 */
data class Medicine(
    val id: String,
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    /** 批次号：同药同批判定锚点，同药不同批 → 不同批次。 */
    val batchNo: String? = null,
    val traceCode: String? = null,
    val photoUrl: String? = null,
    val familyId: String? = null,
    val memberId: String? = null,
    val usageNote: String? = null,
    /** 字段（身份/效期）来源：ai_candidate / manual / authoritative。 */
    val source: String = SOURCE_MANUAL,
    /** 建档来源，供 M1 区分视觉冷启动建档。 */
    val identitySource: IdentitySource = IdentitySource.MANUAL,
    /** 有板还没贴标签 → 网页提示「待补标签」。 */
    val needsTag: Boolean = false,
) {
    companion object {
        const val SOURCE_AI_CANDIDATE = "ai_candidate"
        const val SOURCE_MANUAL = "manual"
        const val SOURCE_AUTHORITATIVE = "authoritative"
    }
}

/** 过期状态，口径与后台 ExpiryStatusCalculator 一致；解析失败一律 UNKNOWN，绝不放行。 */
enum class ExpiryStatus(val wire: String) {
    VALID("valid"),
    EXPIRING("expiring"),
    EXPIRED("expired"),
    UNKNOWN("unknown"),
}

/** 建档来源（v3.5 预留）：区分碰标签、扫码、视觉候选与手工录入。 */
enum class IdentitySource(val wire: String) {
    NFC("nfc"),
    SCAN("scan"),
    VISION_CANDIDATE("vision_candidate"),
    MANUAL("manual"),
    ;

    companion object {
        fun fromWire(value: String?): IdentitySource =
            entries.firstOrNull { it.wire == value } ?: MANUAL
    }
}

/** 识别通道（v3.5 预留）：nfc 为默认，vision / fallback 供 M1 视觉降级。 */
enum class RecognitionMode(val wire: String) {
    NFC("nfc"),
    VISION("vision"),
    FALLBACK("fallback"),
    ;

    companion object {
        fun fromWire(value: String?): RecognitionMode = when (value) {
            VISION.wire -> VISION
            FALLBACK.wire -> FALLBACK
            else -> NFC
        }
    }
}
