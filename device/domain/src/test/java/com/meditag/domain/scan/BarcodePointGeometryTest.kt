package com.meditag.domain.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodePointGeometryTest {

    private val origW = 640
    private val origH = 480

    /** 与 ZxingBarcodeScanner.rotateLumaClockwise 完全一致的正向映射，用于构造测试输入。 */
    private fun forwardRotatePoint(x: Float, y: Float, rotation: Int): Triple<Float, Float, Pair<Int, Int>> {
        var px = x
        var py = y
        var w = origW
        var h = origH
        repeat(rotation) {
            // 顺时针 90°：旧 (x,y) → 新 (h-1-y, x)，宽高互换。
            val nx = h - 1f - py
            val ny = px
            px = nx
            py = ny
            val nw = h
            val nh = w
            w = nw
            h = nh
        }
        return Triple(px, py, w to h)
    }

    @Test
    fun rotationZero_isIdentityNormalized() {
        val out = BarcodePointGeometry.unrotateNormalize(
            points = listOf(0f to 0f, 639f to 479f, 320f to 240f),
            rotatedWidth = origW,
            rotatedHeight = origH,
            rotations = 0,
        )
        assertEquals(3, out.size)
        assertEquals(0f, out[0].x, 1e-6f)
        assertEquals(0f, out[0].y, 1e-6f)
        assertEquals(639f / origW, out[1].x, 1e-6f)
        assertEquals(479f / origH, out[1].y, 1e-6f)
        assertEquals(0.5f, out[2].x, 2e-3f)
        assertEquals(0.5f, out[2].y, 2e-3f)
    }

    @Test
    fun allRotations_roundTripBackToOriginalNormalized() {
        val originals = listOf(
            0f to 0f,
            639f to 0f,
            0f to 479f,
            639f to 479f,
            123f to 456f,
            512f to 300f,
        )
        for (rotation in 0..3) {
            for ((ox, oy) in originals) {
                val (rx, ry, dims) = forwardRotatePoint(ox, oy, rotation)
                val out = BarcodePointGeometry.unrotateNormalize(
                    points = listOf(rx to ry),
                    rotatedWidth = dims.first,
                    rotatedHeight = dims.second,
                    rotations = rotation,
                ).single()
                assertEquals("rot=$rotation x for ($ox,$oy)", ox / origW, out.x, 2e-3f)
                assertEquals("rot=$rotation y for ($ox,$oy)", oy / origH, out.y, 2e-3f)
                assertTrue(out.x in 0f..1f && out.y in 0f..1f)
            }
        }
    }

    @Test
    fun invalidInputs_returnEmpty() {
        assertTrue(BarcodePointGeometry.unrotateNormalize(emptyList(), 10, 10, 0).isEmpty())
        assertTrue(BarcodePointGeometry.unrotateNormalize(listOf(1f to 1f), 0, 10, 0).isEmpty())
        assertTrue(BarcodePointGeometry.unrotateNormalize(listOf(1f to 1f), 10, 0, 0).isEmpty())
        // NaN 点被丢弃而不是污染结果。
        val out = BarcodePointGeometry.unrotateNormalize(
            points = listOf(Float.NaN to 1f, 2f to 2f),
            rotatedWidth = 10,
            rotatedHeight = 10,
            rotations = 0,
        )
        assertEquals(1, out.size)
        assertEquals(0.2f, out.single().x, 1e-6f)
    }

    @Test
    fun rotationsAreModuloFour() {
        val viaOne = BarcodePointGeometry.unrotateNormalize(listOf(5f to 7f), 20, 30, 1)
        val viaFive = BarcodePointGeometry.unrotateNormalize(listOf(5f to 7f), 20, 30, 5)
        assertEquals(viaOne, viaFive)
    }
}
