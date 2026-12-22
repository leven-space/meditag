package com.meditag.domain.theme

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 方案 B「清砚」浅色配色的对比度守门测试（WCAG AA 正文 ≥4.5:1）。
 * 颜色常量放 domain（纯 JVM，无 Android 依赖），presentation 层直接引用，避免两套色值漂移。
 */
class ColorContrastTest {

    private fun assertContrast(name: String, fg: Long, bg: Long) {
        val ratio = ContrastRatio.of(fg, bg)
        assertTrue(
            "$name ${ElderlyPalette.hex(fg)} on ${ElderlyPalette.hex(bg)} = " +
                "${"%.2f".format(ratio)}:1 below 4.5:1",
            ratio >= 4.5,
        )
    }

    @Test
    fun `text colors pass WCAG AA on every light surface`() {
        val backgrounds = listOf(
            "background" to ElderlyPalette.Background,
            "surface" to ElderlyPalette.Surface,
            "surfaceVariant" to ElderlyPalette.SurfaceVariant,
        )
        val foregrounds = mapOf(
            "onSurface" to ElderlyPalette.OnSurface,
            "onSurfaceVariant" to ElderlyPalette.OnSurfaceVariant,
        )
        for ((name, fg) in foregrounds) {
            for ((bgName, bg) in backgrounds) {
                assertContrast("$name/$bgName", fg, bg)
            }
        }
    }

    @Test
    fun `button label on brand colors passes WCAG AA`() {
        assertContrast("onPrimary/primary", ElderlyPalette.OnPrimary, ElderlyPalette.Primary)
        assertContrast("onRecognize/recognize", ElderlyPalette.OnRecognize, ElderlyPalette.Recognize)
    }

    @Test
    fun `brand accents remain readable as text on white cards`() {
        // 首页固定卡底部的彩色操作文字画在白卡上
        assertContrast("primary/surface", ElderlyPalette.Primary, ElderlyPalette.Surface)
        assertContrast("recognize/surface", ElderlyPalette.Recognize, ElderlyPalette.Surface)
    }

    @Test
    fun `soft brand containers pass WCAG AA with their dark text`() {
        assertContrast("onPrimaryContainer/primaryContainer", ElderlyPalette.OnPrimaryContainer, ElderlyPalette.PrimaryContainer)
        assertContrast("onRecognizeSoft/recognizeSoft", ElderlyPalette.OnRecognizeSoft, ElderlyPalette.RecognizeSoft)
    }

    @Test
    fun `status badges use white glyphs on solid colors with WCAG AA`() {
        assertContrast("onValid/valid", ElderlyPalette.OnValid, ElderlyPalette.Valid)
        assertContrast("onExpiring/expiring", ElderlyPalette.OnExpiring, ElderlyPalette.Expiring)
        assertContrast("onExpired/expired", ElderlyPalette.OnExpired, ElderlyPalette.Expired)
        assertContrast("onUnknown/unknown", ElderlyPalette.OnUnknown, ElderlyPalette.Unknown)
    }

    @Test
    fun `status banners use dark text on soft backgrounds with WCAG AA`() {
        assertContrast("onValidSoft/validSoft", ElderlyPalette.OnValidSoft, ElderlyPalette.ValidSoft)
        assertContrast("onExpiringSoft/expiringSoft", ElderlyPalette.OnExpiringSoft, ElderlyPalette.ExpiringSoft)
        assertContrast("onExpiredSoft/expiredSoft", ElderlyPalette.OnExpiredSoft, ElderlyPalette.ExpiredSoft)
        assertContrast("onUnknownSoft/unknownSoft", ElderlyPalette.OnUnknownSoft, ElderlyPalette.UnknownSoft)
    }
}
