package com.meditag.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WritePackTagsTest {

    private val useCase = WritePackTags()

    @Test
    fun `按板数生成逐板大字引导且序号从1开始`() {
        val steps = useCase.plan(3)

        assertEquals(3, steps.size)
        assertEquals(listOf(1, 2, 3), steps.map { it.packIndex })
        assertTrue(steps[0].title.contains("第 1 板"))
        assertTrue(steps[0].hint.contains("贴近手机背面"))
        assertTrue(steps[2].hint.contains("确认入库"))
        assertTrue(steps.all { it.totalPacks == 3 })
    }

    @Test
    fun `板数超出范围时拒绝生成步骤`() {
        try {
            useCase.plan(0)
            fail("应拒绝 0 板")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("板数"))
        }
        try {
            useCase.plan(WritePackTags.MAX_PACKS + 1)
            fail("应拒绝超过上限")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("板数"))
        }
    }

    @Test
    fun `三块板分别写不同UID时校验全绿`() {
        val audit = useCase.audit(listOf("04a1b2c3", "04:B2:C4:D5", "04C3D5E6"))

        assertTrue(audit.allOk)
        assertTrue(audit.allWritten)
        assertEquals(3, audit.completedCount)
        assertEquals("04A1B2C3", audit.entries[0].uid)
    }

    @Test
    fun `缺标签标记MISSING且不允许提交`() {
        val audit = useCase.audit(listOf("04A1B2C3", null))

        assertFalse(audit.allOk)
        assertFalse(audit.allWritten)
        assertEquals(TagWriteFailure.MISSING, audit.entries[1].failure)
        assertEquals(1, audit.completedCount)
        assertEquals(2, audit.firstFailure()?.packIndex)
    }

    @Test
    fun `编号非法标记MALFORMED`() {
        val audit = useCase.audit(listOf("XYZ", "04A1B2C3"))

        assertEquals(TagWriteFailure.MALFORMED, audit.entries[0].failure)
        assertFalse(audit.allOk)
    }

    @Test
    fun `两块板贴同一张标签标记DUPLICATE`() {
        val audit = useCase.audit(listOf("04A1B2C3", "04a1:b2:c3"))

        assertEquals(TagWriteFailure.DUPLICATE, audit.entries[1].failure)
        assertFalse(audit.allOk)
    }
}
