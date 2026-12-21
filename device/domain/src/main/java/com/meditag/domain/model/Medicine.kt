package com.meditag.domain.model

/** 药品领域模型。纯 Kotlin，不依赖 Android 框架。 */
data class Medicine(
    val id: String,
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val nfcUid: String? = null,
    val familyId: String? = null,
    val source: String = "manual",
    /** 追溯码/条码：来自端侧扫码或确认后的 AI 候选，用于写入自包含 NFC 标签。 */
    val traceCode: String? = null,
    /** 入库时关联保存的识别照片元数据（设备端相对路径；老档案默认空列表）。 */
    val photos: List<MedicinePhotoRef> = emptyList(),
)

enum class ExpiryStatus { VALID, EXPIRING, EXPIRED, UNKNOWN }
