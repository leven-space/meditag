package com.meditag.app.camera

import androidx.camera.core.ImageProxy
import com.meditag.domain.capture.RoiGeometry

/**
 * 引导框 ROI 的显示坐标比例（相对 PreviewView 可见视口，左上为原点）。
 * 与 EntryScreen 全屏取景引导框对齐：居中、50% 宽 × 47% 高（约 422×156dp）；
 * 判定略放大一点容错，避免框边文字被裁掉导致误判「没看到字」。
 */
object RoiSpec {
    const val LEFT = 0.25f
    const val RIGHT = 0.75f
    const val TOP = 0.25f
    const val BOTTOM = 0.72f
}

/** 整帧 Y 平面灰度（给实时扫码用：码可能出现在画面任意位置，不能裁 ROI）。 */
object FullFrameLuma {

    private const val MAX_SIDE = 640

    /** [reuse] 传入同尺寸数组可复用上一帧缓冲，避免每帧分配约 300KB。 */
    fun read(proxy: ImageProxy, reuse: ByteArray? = null): LumaRoi? {
        val plane = proxy.planes.firstOrNull() ?: return null
        val width = proxy.width
        val height = proxy.height
        if (width <= 0 || height <= 0) return null
        val step = maxOf(1, maxOf(width, height) / MAX_SIDE)
        val outW = width / step
        val outH = height / step
        val size = outW * outH
        if (outW <= 0 || outH <= 0) return null
        val buffer = plane.buffer
        val limit = buffer.limit()
        val rowStride = plane.rowStride
        val colStep = step * plane.pixelStride
        val luma = if (reuse != null && reuse.size == size) reuse else ByteArray(size)
        for (oy in 0 until outH) {
            var index = oy * step * rowStride
            val outRow = oy * outW
            for (ox in 0 until outW) {
                luma[outRow + ox] = if (index in 0 until limit) buffer.get(index) else 0
                index += colStep
            }
        }
        return LumaRoi(outW, outH, luma)
    }
}

/** 裁剪后的取景框亮度（Y）平面。 */
class LumaRoi(
    val width: Int,
    val height: Int,
    val luma: ByteArray,
) {
    /** 抽样平均亮度（0..1）：给补光灯的暗光判定用，最多抽约 4000 个点，避免每帧全量扫描。 */
    fun averageBrightness(): Float {
        if (luma.isEmpty()) return 0f
        val step = maxOf(1, luma.size / MAX_BRIGHTNESS_SAMPLES)
        var sum = 0L
        var count = 0
        var index = 0
        while (index < luma.size) {
            sum += luma[index].toInt() and 0xFF
            count += 1
            index += step
        }
        return (sum.toFloat() / count) / 255f
    }

    private companion object {
        const val MAX_BRIGHTNESS_SAMPLES = 4000
    }
}

/**
 * 从 CameraX ImageProxy 的 Y 平面按「显示方向」裁出引导框 ROI。
 * 旋转映射交给 domain 的 [RoiGeometry]（纯 Kotlin 单测守门）；
 * 本对象只负责按步长抽样读取 buffer，在分析线程执行。
 */
object RoiCrop {

    private const val MAX_ROI_WIDTH = 480
    private const val MAX_ROI_HEIGHT = 360

    fun cropLuma(proxy: ImageProxy, viewportAspect: Float): LumaRoi? {
        val plane = proxy.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val sensorW = proxy.width
        val sensorH = proxy.height
        if (sensorW <= 0 || sensorH <= 0) return null
        val rotation = proxy.imageInfo.rotationDegrees
        val displayW = RoiGeometry.displayWidth(rotation, sensorW, sensorH)
        val displayH = RoiGeometry.displayHeight(rotation, sensorW, sensorH)

        val rect = RoiGeometry.viewportRectToDisplayRect(
            displayWidth = displayW,
            displayHeight = displayH,
            viewportAspect = viewportAspect,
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
        val rotationNormalized = ((rotation % 360) + 360) % 360
        val x0 = rect[0]
        val y0 = rect[1]
        val rowStepX = stepX * pixelStride
        val colStepX = stepX * rowStride

        // 按旋转方向展开成「每行起点 + 固定步长」的线性下标推进，
        // 避免逐像素调用映射函数与分配 PixelPoint（480×360 ROI 每帧少分配约 17 万个对象）。
        for (oy in 0 until outH) {
            val displayY = y0 + oy * stepY
            val (base, delta) = when (rotationNormalized) {
                90 -> (sensorH - 1 - x0) * rowStride + displayY * pixelStride to -colStepX
                180 -> (sensorH - 1 - displayY) * rowStride + (sensorW - 1 - x0) * pixelStride to -rowStepX
                270 -> x0 * rowStride + (sensorW - 1 - displayY) * pixelStride to colStepX
                else -> displayY * rowStride + x0 * pixelStride to rowStepX
            }
            var index = base
            val outRow = oy * outW
            for (ox in 0 until outW) {
                luma[outRow + ox] = if (index in 0 until limit) buffer.get(index) else 0
                index += delta
            }
        }
        return LumaRoi(outW, outH, luma)
    }
}
