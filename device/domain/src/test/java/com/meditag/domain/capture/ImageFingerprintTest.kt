package com.meditag.domain.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 重复拍照拦截：同一图案轻微明暗变化仍判重复，换一面/换布局必须能区分。 */
class ImageFingerprintTest {

    private val width = 90
    private val height = 60

    private fun blocks(shiftX: Int = 0, offset: Int = 0): ByteArray =
        ByteArray(width * height) { index ->
            val x = ((index % width) + shiftX) % width
            val y = index / width
            val value = if ((x / 10 + y / 7) % 2 == 0) 210 else 40
            (value + offset).toByte()
        }

    @Test
    fun `identical frames are duplicates with zero distance`() {
        val a = ImageFingerprint.dhash(blocks(), width, height)
        val b = ImageFingerprint.dhash(blocks(), width, height)

        assertEquals(0, ImageFingerprint.hammingDistance(a, b))
        assertTrue(ImageFingerprint.isDuplicate(a, b))
    }

    @Test
    fun `same face with slight brightness change is still detected as duplicate`() {
        val a = ImageFingerprint.dhash(blocks(), width, height)
        val b = ImageFingerprint.dhash(blocks(offset = 8), width, height)

        assertTrue(
            "distance=${ImageFingerprint.hammingDistance(a, b)}",
            ImageFingerprint.isDuplicate(a, b),
        )
    }

    @Test
    fun `shifted or redesigned face is no longer duplicate`() {
        val a = ImageFingerprint.dhash(blocks(), width, height)
        val shifted = ImageFingerprint.dhash(blocks(shiftX = 10), width, height)

        assertFalse(
            "shifted distance=${ImageFingerprint.hammingDistance(a, shifted)}",
            ImageFingerprint.isDuplicate(a, shifted),
        )
    }

    @Test
    fun `opposite gradients differ in every bit`() {
        val increasing = ByteArray(width * height) { (it % width * 2).toByte() }
        val decreasing = ByteArray(width * height) { (255 - (it % width * 2)).toByte() }

        val a = ImageFingerprint.dhash(increasing, width, height)
        val b = ImageFingerprint.dhash(decreasing, width, height)

        assertEquals(64, ImageFingerprint.hammingDistance(a, b))
        assertFalse(ImageFingerprint.isDuplicate(a, b))
    }
}
