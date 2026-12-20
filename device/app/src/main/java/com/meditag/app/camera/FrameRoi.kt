package com.meditag.app.camera

import androidx.camera.core.ImageProxy
import com.meditag.domain.capture.RoiGeometry

/**
 * 引导框 ROI 的显示坐标比例（相对摄像头可见画面，左上为原点）。
 * 与 EntryScreen 的取景框大致对齐：居中偏上、约 68% 宽 × 48% 高；
 * 判定略放大一点容错，避免框边文字被裁掉导致误判「没看到字」。
 */
object RoiSpec {
    const val LEFT = 0.16f
    const val RIGHT = 0.84f
    const val TOP = 0.14f
    const val BOTTOM = 0.62f
}

/** 裁剪后的取景框亮度（Y）平面。 */
class LumaRoi(
    val width: Int,
    val height: Int,
    val luma: ByteArray,
)

/**
 * 从 CameraX ImageProxy 的 Y 平面按「显示方向」裁出引导框 ROI。
 * 旋转映射交给 domain 的 [RoiGeometry]（纯 Kotlin 单测守门）；
 * 本对象只负责按步长抽样读取 buffer，在分析线程执行。
 */
object RoiCrop {

    private const val MAX_ROI_WIDTH = 480
    private const val MAX_ROI_HEIGHT = 360

    fun cropLuma(proxy: ImageProxy): LumaRoi? {
        val plane = proxy.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val sensorW = proxy.width
        val sensorH = proxy.height
        if (sensorW <= 0 || sensorH <= 0) return null
        val rotation = proxy.imageInfo.rotationDegrees
        val displayW = RoiGeometry.displayWidth(rotation, sensorW, sensorH)
        val displayH = RoiGeometry.displayHeight(rotation, sensorW, sensorH)

        val rect = RoiGeometry.roiRect(
            displayWidth = displayW,
            displayHeight = displayH,
            left = RoiSpec.LEFT,
            right = RoiSpec.RIGHT,
            top = RoiSpec.TOP,
            bottom = RoiSpec.BOTTOM,
        )
        val roiW = rect[2] - rect[0]
        val roiH = rect[3] - rect[1]
        val stepX = maxOf(1, roiW / MAX_ROI_WIDTH)
        val stepY = maxOf(1, roiH / MAX_ROI_HEIGHT)
        val outW = roiW / stepX
        val outH = roiH / stepY
        if (outW <= 0 || outH <= 0) return null

        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val limit = buffer.limit()
        val luma = ByteArray(outW * outH)

        for (oy in 0 until outH) {
            val displayY = rect[1] + oy * stepY
            for (ox in 0 until outW) {
                val displayX = rect[0] + ox * stepX
                val point = RoiGeometry.displayToSensor(displayX, displayY, rotation, sensorW, sensorH)
                val index = point.y * rowStride + point.x * pixelStride
                luma[oy * outW + ox] = if (index in 0 until limit) buffer.get(index) else 0
            }
        }
        return LumaRoi(outW, outH, luma)
    }
}
