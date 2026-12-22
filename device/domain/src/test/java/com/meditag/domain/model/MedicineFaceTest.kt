package com.meditag.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 六面引导顺序：正面 → 背面 → 左侧 → 右侧 → 顶面 → 底面；CODE 是额外证据面，不参与引导。 */
class MedicineFaceTest {

    @Test
    fun `guided faces advance in stable order and stop after bottom`() {
        // 六个引导面 + 一个条码证据面。
        assertEquals(7, MedicineFace.entries.size)
        assertEquals(
            listOf(
                MedicineFace.FRONT,
                MedicineFace.BACK,
                MedicineFace.LEFT,
                MedicineFace.RIGHT,
                MedicineFace.TOP,
                MedicineFace.BOTTOM,
            ),
            MedicineFace.GUIDED_FACES,
        )
        assertEquals(MedicineFace.BACK, MedicineFace.FRONT.next())
        assertEquals(MedicineFace.BOTTOM, MedicineFace.TOP.next())
        assertNull(MedicineFace.BOTTOM.next())
        assertEquals(5, MedicineFace.BOTTOM.order)
        assertEquals("正面", MedicineFace.FRONT.label)
    }

    @Test
    fun `code evidence face is excluded from guided progression`() {
        assertEquals("条码面", MedicineFace.CODE.label)
        assertEquals(6, MedicineFace.CODE.order)
        assertFalse(MedicineFace.CODE.isGuidedCaptureFace)
        // CODE 不推进到任何面，也不会被当作引导面。
        assertNull(MedicineFace.CODE.next())
        assertTrue(MedicineFace.FRONT.isGuidedCaptureFace)
        assertTrue(MedicineFace.BOTTOM.isGuidedCaptureFace)
    }
}
