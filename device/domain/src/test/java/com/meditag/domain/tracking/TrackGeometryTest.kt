package com.meditag.domain.tracking

import com.meditag.domain.model.NormPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackGeometryTest {

    @Test
    fun boundingRect_ofFourCorners() {
        val box = TrackGeometry.boundingRect(
            listOf(
                NormPoint(0.2f, 0.3f),
                NormPoint(0.8f, 0.25f),
                NormPoint(0.75f, 0.7f),
                NormPoint(0.22f, 0.72f),
            ),
        )
        requireNotNull(box)
        assertEquals(0.2f, box.left, 1e-6f)
        assertEquals(0.25f, box.top, 1e-6f)
        assertEquals(0.8f, box.right, 1e-6f)
        assertEquals(0.72f, box.bottom, 1e-6f)
    }

    @Test
    fun boundingRect_rejectsEmptyAndDegenerate() {
        assertNull(TrackGeometry.boundingRect(emptyList()))
        assertNull(TrackGeometry.boundingRect(listOf(NormPoint(0.5f, 0.5f), NormPoint(0.5f, 0.6f))))
        assertNull(TrackGeometry.boundingRect(listOf(NormPoint(Float.NaN, 0.5f))))
    }

    @Test
    fun expandAboutCenter() {
        val r = NormRect(0.3f, 0.4f, 0.5f, 0.6f) // w=0.2 h=0.2 center .4,.5
        val e = TrackGeometry.expand(r, 2f)
        assertEquals(0.2f, e.left, 1e-6f)
        assertEquals(0.3f, e.top, 1e-6f)
        assertEquals(0.6f, e.right, 1e-6f)
        assertEquals(0.7f, e.bottom, 1e-6f)
    }

    @Test
    fun iou_basicAndDisjoint() {
        val a = NormRect(0f, 0f, 0.5f, 0.5f)
        val same = NormRect(0f, 0f, 0.5f, 0.5f)
        assertEquals(1f, TrackGeometry.iou(a, same), 1e-6f)

        val half = NormRect(0f, 0f, 0.25f, 0.5f) // 与 a 相交面积 .125, 并 .25+.125-.125=.25
        assertEquals(0.5f, TrackGeometry.iou(a, half), 1e-6f)

        val disjoint = NormRect(0.6f, 0.6f, 0.8f, 0.8f)
        assertEquals(0f, TrackGeometry.iou(a, disjoint), 1e-6f)
    }

    @Test
    fun cornersOrderAndRoundTrip() {
        val r = NormRect(0.1f, 0.2f, 0.8f, 0.9f)
        val corners = TrackGeometry.corners(r)
        assertEquals(4, corners.size)
        assertEquals(NormPoint(0.1f, 0.2f), corners[0])
        assertEquals(NormPoint(0.8f, 0.2f), corners[1])
        assertEquals(NormPoint(0.8f, 0.9f), corners[2])
        assertEquals(NormPoint(0.1f, 0.9f), corners[3])
        assertEquals(r, TrackGeometry.boundingRect(corners))
    }

    @Test
    fun plausibleAspectFiltersWildShapes() {
        assertTrue(TrackGeometry.hasPlausibleAspect(NormRect(0.1f, 0.2f, 0.8f, 0.8f)))
        // 极端细长（光流爆炸框）应被拒。
        assertFalse(TrackGeometry.hasPlausibleAspect(NormRect(0.1f, 0.5f, 0.9f, 0.505f)))
        assertFalse(TrackGeometry.hasPlausibleAspect(NormRect(0.1f, 0.1f, 0.1f, 0.9f)))
    }

    @Test
    fun sizeChangeRatioSymmetric() {
        val small = NormRect(0.2f, 0.2f, 0.4f, 0.4f) // area .04
        val big = NormRect(0.2f, 0.2f, 0.6f, 0.6f) // area .16 = 4x
        assertEquals(4f, TrackGeometry.sizeChangeRatio(small, big), 1e-5f)
        assertEquals(4f, TrackGeometry.sizeChangeRatio(big, small), 1e-5f)
    }
}
