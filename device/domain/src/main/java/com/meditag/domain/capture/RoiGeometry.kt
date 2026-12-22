package com.meditag.domain.capture

import com.meditag.domain.model.NormPoint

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

    // ---------------------------------------------------------------------
    // 归一化坐标链路（主体追踪 / Compose Overlay 使用）
    //
    // 追踪器在「未旋转的 sensor 分析帧」上工作，Overlay 在 PreviewView 视口归一化空间绘制，
    // 中间经过两道变换：sensor ──旋转──▶ 显示帧 ──FILL_CENTER 裁切──▶ 预览视口。
    // 每道都提供正反函数，保证种子（视口引导框→sensor）与结果（sensor 四边形→视口）可往返。
    // ---------------------------------------------------------------------

    /** sensor 归一化点 → 显示方向帧归一化点（rotationDegrees = sensor 顺时针到显示的角度）。 */
    fun sensorNormalizedToDisplay(sx: Float, sy: Float, rotationDegrees: Int): NormPoint =
        when (normalize(rotationDegrees)) {
            90 -> NormPoint(1f - sy, sx)
            180 -> NormPoint(1f - sx, 1f - sy)
            270 -> NormPoint(sy, 1f - sx)
            else -> NormPoint(sx, sy)
        }

    /** 显示方向帧归一化点 → sensor 归一化点（[sensorNormalizedToDisplay] 的逆变换）。 */
    fun displayNormalizedToSensor(dx: Float, dy: Float, rotationDegrees: Int): NormPoint =
        when (normalize(rotationDegrees)) {
            90 -> NormPoint(dy, 1f - dx)
            180 -> NormPoint(1f - dx, 1f - dy)
            270 -> NormPoint(1f - dy, dx)
            else -> NormPoint(dx, dy)
        }

    /**
     * 显示帧归一化点 → PreviewView 视口归一化点（FILL_CENTER）。
     *
     * @param displayAspect 显示方向帧宽/高（如竖屏预览为 9/16）。
     * @param viewportAspect PreviewView 可见区域宽/高。
     */
    fun displayNormalizedToViewport(
        dx: Float,
        dy: Float,
        displayAspect: Float,
        viewportAspect: Float,
    ): NormPoint = fillCenterMap(dx, dy, displayAspect, viewportAspect, forward = true)

    /** 视口归一化点 → 显示帧归一化点（[displayNormalizedToViewport] 的逆变换）。 */
    fun viewportNormalizedToDisplay(
        vx: Float,
        vy: Float,
        displayAspect: Float,
        viewportAspect: Float,
    ): NormPoint = fillCenterMap(vx, vy, displayAspect, viewportAspect, forward = false)

    /** sensor 归一化点 → 视口归一化点（旋转 + FILL_CENTER 组合）。 */
    fun sensorNormalizedToViewport(
        sx: Float,
        sy: Float,
        rotationDegrees: Int,
        displayAspect: Float,
        viewportAspect: Float,
    ): NormPoint {
        val d = sensorNormalizedToDisplay(sx, sy, rotationDegrees)
        return displayNormalizedToViewport(d.x, d.y, displayAspect, viewportAspect)
    }

    /** 视口归一化点 → sensor 归一化点（FILL_CENTER 逆 + 旋转逆组合）。 */
    fun viewportNormalizedToSensor(
        vx: Float,
        vy: Float,
        rotationDegrees: Int,
        displayAspect: Float,
        viewportAspect: Float,
    ): NormPoint {
        val d = viewportNormalizedToDisplay(vx, vy, displayAspect, viewportAspect)
        return displayNormalizedToSensor(d.x, d.y, rotationDegrees)
    }

    /**
     * FILL_CENTER 正/反映射。把显示帧建模为 [displayAspect] × 1 的矩形，等比放大铺满
     * [viewportAspect] × 1 的视口，超出部分居中裁掉。
     */
    private fun fillCenterMap(
        x: Float,
        y: Float,
        displayAspect: Float,
        viewportAspect: Float,
        forward: Boolean,
    ): NormPoint {
        val da = if (displayAspect.isFinite() && displayAspect > 0f) displayAspect else return NormPoint(x, y)
        val va = if (viewportAspect.isFinite() && viewportAspect > 0f) viewportAspect else da
        val scale = maxOf(va / da, 1f)
        val visibleWidth = va / scale
        val visibleHeight = 1f / scale
        val offsetX = (da - visibleWidth) / 2f
        val offsetY = (1f - visibleHeight) / 2f
        return if (forward) {
            // 显示归一化 → 显示逻辑单位 → 视口归一化
            val unitX = x * da
            NormPoint(
                x = (unitX - offsetX) / visibleWidth,
                y = (y - offsetY) / visibleHeight,
            )
        } else {
            // 视口归一化 → 显示逻辑单位 → 显示归一化
            val unitX = offsetX + x * visibleWidth
            val unitY = offsetY + y * visibleHeight
            NormPoint(x = unitX / da, y = unitY)
        }
    }

    private fun isSwapped(rotationDegrees: Int): Boolean {
        val normalized = normalize(rotationDegrees)
        return normalized == 90 || normalized == 270
    }

    private fun normalize(rotationDegrees: Int): Int = ((rotationDegrees % 360) + 360) % 360
}
