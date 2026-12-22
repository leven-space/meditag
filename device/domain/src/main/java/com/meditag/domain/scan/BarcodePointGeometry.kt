package com.meditag.domain.scan

import com.meditag.domain.model.NormPoint

/**
 * 条码角点坐标变换（纯 JVM，可单测）。
 *
 * [com.meditag.data.scan.ZxingBarcodeScanner] 为读横/竖码会把相机 Y 平面顺时针旋转 0/90/180/270°
 * 后再解码，ZXing 返回的 ResultPoint 落在「旋转后位图」坐标系；而主体追踪/Overlay 需要相对
 * **原始分析帧**的归一化坐标。本对象负责把角点反向旋转回原始帧并归一化。
 */
object BarcodePointGeometry {

    /**
     * @param points ZXing 角点在旋转后位图上的像素坐标（x,y）。
     * @param rotatedWidth 旋转后位图宽（= 解码时 currentWidth）。
     * @param rotatedHeight 旋转后位图高（= 解码时 currentHeight）。
     * @param rotations 解码成功前对原始帧施加的顺时针 90° 次数（0..3）。
     */
    fun unrotateNormalize(
        points: List<Pair<Float, Float>>,
        rotatedWidth: Int,
        rotatedHeight: Int,
        rotations: Int,
    ): List<NormPoint> {
        if (rotatedWidth <= 0 || rotatedHeight <= 0 || points.isEmpty()) return emptyList()
        val r = ((rotations % 4) + 4) % 4
        return points.mapNotNull { (px, py) ->
            if (!px.isFinite() || !py.isFinite()) return@mapNotNull null
            // 反旋转公式与 ZxingBarcodeScanner.rotateLumaClockwise 的正向映射严格互逆。
            val mapped = when (r) {
                1 -> UnrotatedPoint(
                    x = py,
                    y = rotatedWidth - 1f - px,
                    originWidth = rotatedHeight.toFloat(),
                    originHeight = rotatedWidth.toFloat(),
                )

                2 -> UnrotatedPoint(
                    x = rotatedWidth - 1f - px,
                    y = rotatedHeight - 1f - py,
                    originWidth = rotatedWidth.toFloat(),
                    originHeight = rotatedHeight.toFloat(),
                )

                3 -> UnrotatedPoint(
                    x = rotatedHeight - 1f - py,
                    y = px,
                    originWidth = rotatedHeight.toFloat(),
                    originHeight = rotatedWidth.toFloat(),
                )

                else -> UnrotatedPoint(
                    x = px,
                    y = py,
                    originWidth = rotatedWidth.toFloat(),
                    originHeight = rotatedHeight.toFloat(),
                )
            }
            NormPoint(
                x = (mapped.x / mapped.originWidth).coerceIn(0f, 1f),
                y = (mapped.y / mapped.originHeight).coerceIn(0f, 1f),
            )
        }
    }

    private data class UnrotatedPoint(
        val x: Float,
        val y: Float,
        val originWidth: Float,
        val originHeight: Float,
    )
}
