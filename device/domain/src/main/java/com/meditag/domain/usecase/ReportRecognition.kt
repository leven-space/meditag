package com.meditag.domain.usecase

import com.meditag.domain.model.RecognitionMode
import com.meditag.domain.model.RecognitionReport
import com.meditag.domain.model.TagUid
import com.meditag.domain.repository.MedicineRepository

/**
 * 识别记录上报用例（纯 JVM，可单测）：碰一碰 / 视觉 / 兜底三类通道统一走这里。
 * 只发一次实时请求（契约 §3.8）；失败抛异常，由页面给「重试上报」按钮，不写本地待报队列。
 */
class ReportRecognition(private val repository: MedicineRepository) {

    suspend operator fun invoke(report: RecognitionReport) {
        require(report.medicineId.isNotBlank()) { "识别记录缺少药品编号" }
        require(report.deviceId.isNotBlank()) { "识别记录缺少设备标识" }
        val uid = TagUid.normalize(report.nfcUid)
        if (report.recognitionMode == RecognitionMode.NFC) {
            require(uid != null) { "碰一碰记录缺少标签编号" }
        }
        repository.reportRecognition(
            report.copy(
                nfcUid = uid,
                // 置信度只对视觉候选有意义，越界值钳到 0..1，避免脏数据进日志
                confidence = report.confidence?.coerceIn(0.0, 1.0),
            ),
        )
    }
}
