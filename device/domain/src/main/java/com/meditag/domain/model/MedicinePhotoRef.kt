package com.meditag.domain.model

/**
 * 已入库药品关联的一张识别照片/视频抽帧元数据（设备端相对路径，便于未来同步到服务端）。
 * 照片二进制存放在应用私有目录 `media/medicines/<medicineId>/` 下，索引只保存相对路径与校验信息。
 * 视频抽帧额外记录 [label]（如「正面停留」「旋转中（约 90°）」）与 [capturedAtMs]（视频内时间戳毫秒）。
 */
data class MedicinePhotoRef(
    val id: String,
    val face: MedicineFace,
    val relativePath: String,
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L,
    val sha256: String? = null,
    val createdAtEpochMs: Long = 0L,
    val label: String? = null,
    val capturedAtMs: Long? = null,
)
