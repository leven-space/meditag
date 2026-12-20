package com.meditag.domain.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 旋转映射正确性：保证屏幕上的引导框与从传感器 Y 平面裁出的 ROI 是同一块画面。 */
class RoiGeometryTest {

    private val sensorW = 640
    private val sensorH = 480

    @Test
    fun `zero rotation maps display pixels directly`() {
        assertEquals(PixelPoint(10, 20), RoiGeometry.displayToSensor(10, 20, 0, sensorW, sensorH))
        assertEquals(640, RoiGeometry.displayWidth(0, sensorW, sensorH))
        assertEquals(480, RoiGeometry.displayHeight(0, sensorW, sensorH))
    }

    @Test
    fun `ninety degree rotation maps display corners to expected sensor pixels`() {
        assertEquals(480, RoiGeometry.displayWidth(90, sensorW, sensorH))
        assertEquals(640, RoiGeometry.displayHeight(90, sensorW, sensorH))
        // 显示左上 → 传感器左下（顺时针转 90° 后回到显示左上）
        assertEquals(PixelPoint(0, 479), RoiGeometry.displayToSensor(0, 0, 90, sensorW, sensorH))
        // 显示右下 → 传感器右上
        assertEquals(PixelPoint(639, 0), RoiGeometry.displayToSensor(479, 639, 90, sensorW, sensorH))
    }

    @Test
    fun `two hundred seventy degree rotation maps display corners to expected sensor pixels`() {
        assertEquals(PixelPoint(639, 0), RoiGeometry.displayToSensor(0, 0, 270, sensorW, sensorH))
        assertEquals(PixelPoint(0, 479), RoiGeometry.displayToSensor(479, 639, 270, sensorW, sensorH))
    }

    @Test
    fun `one hundred eighty degree rotation flips both axes`() {
        assertEquals(PixelPoint(639, 479), RoiGeometry.displayToSensor(0, 0, 180, sensorW, sensorH))
        assertEquals(PixelPoint(0, 0), RoiGeometry.displayToSensor(639, 479, 180, sensorW, sensorH))
    }

    @Test
    fun `every display corner stays inside sensor bounds for all rotations`() {
        for (rotation in listOf(0, 90, 180, 270, -90, 450)) {
            val dw = RoiGeometry.displayWidth(rotation, sensorW, sensorH)
            val dh = RoiGeometry.displayHeight(rotation, sensorW, sensorH)
            for (x in listOf(0, dw - 1)) {
                for (y in listOf(0, dh - 1)) {
                    val point = RoiGeometry.displayToSensor(x, y, rotation, sensorW, sensorH)
                    assertTrue("rotation=$rotation ($x,$y) -> ${point.x},${point.y}", point.x in 0 until sensorW)
                    assertTrue("rotation=$rotation ($x,$y) -> ${point.x},${point.y}", point.y in 0 until sensorH)
                }
            }
        }
    }

    @Test
    fun `roi rect stays centered and above the vertical midpoint`() {
        val rect = RoiGeometry.roiRect(480, 640)

        assertEquals(0.16 * 480, rect[0].toDouble(), 1.0)
        assertEquals(0.14 * 640, rect[1].toDouble(), 1.0)
        assertTrue("right edge near 84%", rect[2] in 402..404)
        assertTrue("bottom edge near 62%", rect[3] in 396..398)
    }
}
