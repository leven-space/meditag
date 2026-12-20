package com.meditag.domain.capture

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 从取景框 ROI 的亮度（Y）平面计算单帧评估指标，全部归一化到 0..1：
 * - 亮度：均值 / 255；
 * - 清晰度：平均 |拉普拉斯| / 255（越糊越小）；
 * - 细节占比：相邻像素灰度差超过阈值的采样点比例；
 * - 稳定度：与上一帧 32×24 块均值网格的平均差，1 为完全静止。
 *
 * 纯 Kotlin、不依赖 Android；luma 为有符号 Byte 的 Y 平面（stride 已去除）。
 */
class FrameSampler {

    private var previousGrid: IntArray? = null

    /** 清空上一帧缓存（切换面 / 重新开始采集时调用）。 */
    fun reset() {
        previousGrid = null
    }

    fun sample(luma: ByteArray, width: Int, height: Int, textCoverage: Float): FrameSample {
        if (width <= 2 || height <= 2 || luma.size < width * height) {
            return FrameSample(0f, 0f, 0f, 0f, textCoverage.coerceIn(0f, 1f))
        }
        val brightness = brightnessOf(luma, width, height)
        val sharpness = sharpnessOf(luma, width, height)
        val detail = detailOf(luma, width, height)
        val stability = stabilityOf(luma, width, height)
        return FrameSample(
            brightness = brightness,
            sharpness = sharpness,
            detail = detail,
            stability = stability,
            textCoverage = textCoverage.coerceIn(0f, 1f),
        )
    }

    private fun brightnessOf(luma: ByteArray, width: Int, height: Int): Float {
        val step = max(1, min(width, height) / 120)
        var sum = 0L
        var count = 0
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                sum += luma[y * width + x].toInt() and 0xFF
                count++
                x += step
            }
            y += step
        }
        return if (count == 0) 0f else (sum.toFloat() / count / 255f).coerceIn(0f, 1f)
    }

    private fun sharpnessOf(luma: ByteArray, width: Int, height: Int): Float {
        val step = max(1, min(width, height) / 96)
        var sum = 0.0
        var count = 0
        var y = 1
        while (y < height - 1) {
            var x = 1
            while (x < width - 1) {
                val center = luma[y * width + x].toInt() and 0xFF
                val left = luma[y * width + x - 1].toInt() and 0xFF
                val right = luma[y * width + x + 1].toInt() and 0xFF
                val up = luma[(y - 1) * width + x].toInt() and 0xFF
                val down = luma[(y + 1) * width + x].toInt() and 0xFF
                sum += abs(center * 4 - left - right - up - down)
                count++
                x += step
            }
            y += step
        }
        if (count == 0) return 0f
        return (sum / count / 255.0).toFloat().coerceIn(0f, 1f)
    }

    private fun detailOf(luma: ByteArray, width: Int, height: Int): Float {
        val step = max(1, min(width, height) / 96)
        var edges = 0
        var count = 0
        var y = 1
        while (y < height - 1) {
            var x = 1
            while (x < width - 1) {
                val left = luma[y * width + x - 1].toInt() and 0xFF
                val right = luma[y * width + x + 1].toInt() and 0xFF
                val up = luma[(y - 1) * width + x].toInt() and 0xFF
                val down = luma[(y + 1) * width + x].toInt() and 0xFF
                if (abs(right - left) + abs(down - up) >= EDGE_THRESHOLD) edges++
                count++
                x += step
            }
            y += step
        }
        return if (count == 0) 0f else (edges.toFloat() / count).coerceIn(0f, 1f)
    }

    private fun stabilityOf(luma: ByteArray, width: Int, height: Int): Float {
        val grid = gridOf(luma, width, height)
        val previous = previousGrid
        previousGrid = grid
        if (previous == null || previous.size != grid.size) return 1f
        var diff = 0L
        for (i in grid.indices) diff += abs(grid[i] - previous[i])
        val meanDiff = diff.toFloat() / grid.size / 255f
        return (1f - meanDiff * 4f).coerceIn(0f, 1f)
    }

    private fun gridOf(luma: ByteArray, width: Int, height: Int): IntArray {
        val grid = IntArray(GRID_COLS * GRID_ROWS)
        for (gy in 0 until GRID_ROWS) {
            val y0 = gy * height / GRID_ROWS
            val y1 = max(y0 + 1, (gy + 1) * height / GRID_ROWS)
            for (gx in 0 until GRID_COLS) {
                val x0 = gx * width / GRID_COLS
                val x1 = max(x0 + 1, (gx + 1) * width / GRID_COLS)
                var sum = 0
                var count = 0
                var y = y0
                while (y < y1 && y < height) {
                    var x = x0
                    while (x < x1 && x < width) {
                        sum += luma[y * width + x].toInt() and 0xFF
                        count++
                        x++
                    }
                    y++
                }
                grid[gy * GRID_COLS + gx] = if (count == 0) 0 else sum / count
            }
        }
        return grid
    }

    private companion object {
        const val GRID_COLS = 32
        const val GRID_ROWS = 24
        /** 相邻像素差之和 ≥ 此值视为有边缘细节（约两个 24 级灰阶跳变）。 */
        const val EDGE_THRESHOLD = 48
    }
}
