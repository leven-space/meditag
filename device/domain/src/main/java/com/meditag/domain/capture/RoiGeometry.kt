package com.meditag.domain.capture

/** 传感器像素坐标。 */
data class PixelPoint(val x: Int, val y: Int)

/**
 * 取景框 ROI 坐标换算（纯 Kotlin 可单测）：
 * ImageAnalysis 的 Y 平面始终是传感器方向，而屏幕上的引导框按显示方向绘制；
 * 横屏锁定下 rotationDegrees 常为 90/270，必须把「显示坐标」逆向映射回「传感器坐标」再取像素，
 * 否则裁剪区域会和屏幕上的框错位。
 */
object RoiGeometry {

    fun displayWidth(rotationDegrees: Int, sensorWidth: Int, sensorHeight: Int): Int =
        if (isSwapped(rotationDegrees)) sensorHeight else sensorWidth

    fun displayHeight(rotationDegrees: Int, sensorWidth: Int, sensorHeight: Int): Int =
        if (isSwapped(rotationDegrees)) sensorWidth else sensorHeight

    /**
     * 把显示方向像素 (displayX, displayY) 映射到传感器像素。
     * rotationDegrees 为把传感器图像顺时针旋转到显示方向所需的角度（0/90/180/270）。
     */
    fun displayToSensor(
        displayX: Int,
        displayY: Int,
        rotationDegrees: Int,
        sensorWidth: Int,
        sensorHeight: Int,
    ): PixelPoint = when (normalize(rotationDegrees)) {
        90 -> PixelPoint(x = displayY, y = sensorHeight - 1 - displayX)
        180 -> PixelPoint(x = sensorWidth - 1 - displayX, y = sensorHeight - 1 - displayY)
        270 -> PixelPoint(x = sensorWidth - 1 - displayY, y = displayX)
        else -> PixelPoint(x = displayX, y = displayY)
    }

    /**
     * 把「预览视口归一化矩形（left/top/right/bottom ∈ 0..1，相对 PreviewView 可见区域）」
     * 映射到显示方向传感器画面的像素矩形。
     *
     * PreviewView 使用 FILL_CENTER 时，相机会按视口宽高比裁掉超出部分：
     * 视口比画面更宽 → 上下裁切；视口比画面更窄 → 左右裁切。屏幕引导框按视口比例绘制，
     * 因此 ROI 必须先还原可见区域在完整显示画面中的位置，否则全屏取景框会与分析区域错位。
     */
    fun viewportRectToDisplayRect(
        displayWidth: Int,
        displayHeight: Int,
        viewportAspect: Float,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
    ): IntArray {
        if (displayWidth <= 0 || displayHeight <= 0) return intArrayOf(0, 0, 1, 1)
        val aspect = if (viewportAspect.isFinite() && viewportAspect > 0f) {
            viewportAspect
        } else {
            displayWidth.toFloat() / displayHeight
        }
        // 把视口归一化为 aspect × 1，按 FILL_CENTER 的较大缩放比计算实际可见画面
        val scale = maxOf(aspect / displayWidth, 1f / displayHeight)
        val visibleWidth = aspect / scale
        val visibleHeight = 1f / scale
        val offsetX = (displayWidth - visibleWidth) / 2f
        val offsetY = (displayHeight - visibleHeight) / 2f
        val x0 = (offsetX + left * visibleWidth).toInt().coerceIn(0, displayWidth - 1)
        val x1 = (offsetX + right * visibleWidth).toInt().coerceIn(x0 + 1, displayWidth)
        val y0 = (offsetY + top * visibleHeight).toInt().coerceIn(0, displayHeight - 1)
        val y1 = (offsetY + bottom * visibleHeight).toInt().coerceIn(y0 + 1, displayHeight)
        return intArrayOf(x0, y0, x1, y1)
    }

    /** 取景框在显示坐标系下的矩形（默认与 Rim 的引导框对齐：居中偏上）。 */
    fun roiRect(
        displayWidth: Int,
        displayHeight: Int,
        left: Float = 0.16f,
        right: Float = 0.84f,
        top: Float = 0.14f,
        bottom: Float = 0.62f,
    ): IntArray {
        val x0 = (displayWidth * left).toInt().coerceIn(0, (displayWidth - 1).coerceAtLeast(0))
        val x1 = (displayWidth * right).toInt().coerceIn(x0 + 1, displayWidth)
        val y0 = (displayHeight * top).toInt().coerceIn(0, (displayHeight - 1).coerceAtLeast(0))
        val y1 = (displayHeight * bottom).toInt().coerceIn(y0 + 1, displayHeight)
        return intArrayOf(x0, y0, x1, y1)
    }

    private fun isSwapped(rotationDegrees: Int): Boolean {
        val normalized = normalize(rotationDegrees)
        return normalized == 90 || normalized == 270
    }

    private fun normalize(rotationDegrees: Int): Int = ((rotationDegrees % 360) + 360) % 360
}
