package com.meditag.domain.capture

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 追踪坐标链路单测：sensor ↔ 显示旋转 ↔ FILL_CENTER 视口的正反变换必须可往返，
 * 否则动态框会和 PreviewView 画面错位（历史上 ROI 映射出过同类 bug）。
 */
class TrackCoordinateMappingTest {

    private val eps = 2e-3f

    @Test
    fun sensorDisplayRoundTripForAllRotations() {
        val points = listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f, 0.37f to 0.61f)
        for (rotation in listOf(0, 90, 180, 270)) {
            for ((sx, sy) in points) {
                val d = RoiGeometry.sensorNormalizedToDisplay(sx, sy, rotation)
                val back = RoiGeometry.displayNormalizedToSensor(d.x, d.y, rotation)
                assertEquals("rot=$rotation x", sx, back.x, eps)
                assertEquals("rot=$rotation y", sy, back.y, eps)
            }
        }
    }

    @Test
    fun knownRotationMappings() {
        // r=90：sensor 左上 (0,0) → 显示 (1,0)；sensor 右下 (1,1) → 显示 (0,1)。
        assertEquals(1f, RoiGeometry.sensorNormalizedToDisplay(0f, 0f, 90).x, eps)
        assertEquals(0f, RoiGeometry.sensorNormalizedToDisplay(0f, 0f, 90).y, eps)
        assertEquals(0f, RoiGeometry.sensorNormalizedToDisplay(1f, 1f, 90).x, eps)
        assertEquals(1f, RoiGeometry.sensorNormalizedToDisplay(1f, 1f, 90).y, eps)
        // r=270：sensor 左上 → 显示 (0,1)。
        assertEquals(0f, RoiGeometry.sensorNormalizedToDisplay(0f, 0f, 270).x, eps)
        assertEquals(1f, RoiGeometry.sensorNormalizedToDisplay(0f, 0f, 270).y, eps)
    }

    @Test
    fun fillCenterIdentityWhenAspectsMatch() {
        val da = 0.5625f // 9:16
        for (p in listOf(0f to 0f, 0.5f to 0.5f, 1f to 1f, 0.25f to 0.75f)) {
            val v = RoiGeometry.displayNormalizedToViewport(p.first, p.second, da, da)
            assertEquals(p.first, v.x, eps)
            assertEquals(p.second, v.y, eps)
            val back = RoiGeometry.viewportNormalizedToDisplay(v.x, v.y, da, da)
            assertEquals(p.first, back.x, eps)
            assertEquals(p.second, back.y, eps)
        }
    }

    @Test
    fun fillCenterRoundTripAcrossAspects() {
        val displayAspects = listOf(0.5625f, 0.75f, 1.0f, 1.7778f)
        val viewportAspects = listOf(0.46f, 0.5625f, 0.7f, 1.0f, 2.0f)
        val points = listOf(0.1f to 0.2f, 0.5f to 0.5f, 0.9f to 0.8f)
        for (da in displayAspects) {
            for (va in viewportAspects) {
                for ((dx, dy) in points) {
                    val v = RoiGeometry.displayNormalizedToViewport(dx, dy, da, va)
                    val back = RoiGeometry.viewportNormalizedToDisplay(v.x, v.y, da, va)
                    assertEquals("da=$da va=$va x", dx, back.x, eps)
                    assertEquals("da=$da va=$va y", dy, back.y, eps)
                }
            }
        }
    }

    @Test
    fun fullChainViewportSensorRoundTrip() {
        val displayAspect = 0.5625f
        val viewportAspect = 0.46f
        for (rotation in listOf(0, 90, 180, 270)) {
            for (p in listOf(0.2f to 0.3f, 0.5f to 0.5f, 0.8f to 0.7f)) {
                val v = RoiGeometry.sensorNormalizedToViewport(
                    p.first, p.second, rotation, displayAspect, viewportAspect,
                )
                val s = RoiGeometry.viewportNormalizedToSensor(
                    v.x, v.y, rotation, displayAspect, viewportAspect,
                )
                assertEquals("rot=$rotation sx", p.first, s.x, eps)
                assertEquals("rot=$rotation sy", p.second, s.y, eps)
            }
        }
    }

    @Test
    fun invalidAspectFallsBackToIdentity() {
        val v = RoiGeometry.displayNormalizedToViewport(0.3f, 0.4f, 0f, 0.5f)
        assertEquals(0.3f, v.x, eps)
        assertEquals(0.4f, v.y, eps)
    }
}
