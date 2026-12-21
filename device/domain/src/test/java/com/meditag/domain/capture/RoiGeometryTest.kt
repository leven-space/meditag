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

    @Test
    fun `wide viewport maps guide frame to center band of sensor`() {
        // 横屏 4:3 传感器画面 640×480，全屏视口宽高比 845/335 ≈ 2.52（FILL_CENTER 上下裁切）
        val rect = RoiGeometry.viewportRectToDisplayRect(
            displayWidth = 640,
            displayHeight = 480,
            viewportAspect = 845f / 335f,
            left = 0.25f,
            right = 0.75f,
            top = 0.25f,
            bottom = 0.72f,
        )

        // 可见宽度 = 640，可见高度 = 640 / 2.522 ≈ 253.8，上下各裁掉约 113px
        assertEquals(160, rect[0])
        assertTrue("top=${rect[1]}", rect[1] in 176..177)
        assertEquals(480, rect[2])
        assertTrue("bottom=${rect[3]}", rect[3] in 295..297)
    }

    @Test
    fun `tall viewport maps guide frame to center band horizontally`() {
        // 视口接近 1:1，而显示画面是 4:3：FILL_CENTER 左右裁切
        val rect = RoiGeometry.viewportRectToDisplayRect(
            displayWidth = 640,
            displayHeight = 480,
            viewportAspect = 1f,
            left = 0.25f,
            right = 0.75f,
            top = 0.25f,
            bottom = 0.75f,
        )

        // 可见宽度 = 480，左右各裁 80px
        assertEquals(200, rect[0])
        assertEquals(120, rect[1])
        assertEquals(440, rect[2])
        assertEquals(360, rect[3])
    }

    @Test
    fun `matching aspect viewport covers full sensor frame`() {
        val rect = RoiGeometry.viewportRectToDisplayRect(
            displayWidth = 640,
            displayHeight = 480,
            viewportAspect = 640f / 480f,
            left = 0.25f,
            right = 0.75f,
            top = 0.25f,
            bottom = 0.75f,
        )

        assertEquals(160, rect[0])
        assertEquals(120, rect[1])
        assertEquals(480, rect[2])
        assertEquals(360, rect[3])
    }
}
