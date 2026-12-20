package com.meditag.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 六面引导顺序：正面 → 背面 → 左侧 → 右侧 → 顶面 → 底面。 */
class MedicineFaceTest {

    @Test
    fun `faces advance in stable order and stop after the last one`() {
        assertEquals(6, MedicineFace.entries.size)
        assertEquals(MedicineFace.BACK, MedicineFace.FRONT.next())
        assertEquals(MedicineFace.BOTTOM, MedicineFace.TOP.next())
        assertNull(MedicineFace.BOTTOM.next())
        assertEquals(5, MedicineFace.BOTTOM.order)
        assertEquals("正面", MedicineFace.FRONT.label)
    }
}
