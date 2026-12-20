package com.meditag.domain.theme

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 深色高端医疗配色的对比度守门测试（WCAG AA 正文 ≥4.5:1）。
 * 颜色常量放 domain（纯 JVM，无 Android 依赖），presentation 层直接引用，避免两套色值漂移。
 */
class ColorContrastTest {

    @Test
    fun `all foreground colors pass WCAG AA on every dark surface`() {
        val backgrounds = listOf(
            ElderlyPalette.Background,
            ElderlyPalette.Surface,
            ElderlyPalette.SurfaceVariant,
        )
        val foregrounds = mapOf(
            "onSurface" to ElderlyPalette.OnSurface,
            "primary" to ElderlyPalette.Primary,
            "valid" to ElderlyPalette.Valid,
            "expiring" to ElderlyPalette.Expiring,
            "expired" to ElderlyPalette.Expired,
            "unknown" to ElderlyPalette.Unknown,
        )
        for ((name, fg) in foregrounds) {
            for (bg in backgrounds) {
                val ratio = ContrastRatio.of(fg, bg)
                assertTrue(
                    "$name ${ElderlyPalette.hex(fg)} on ${ElderlyPalette.hex(bg)} = " +
                        "${"%.2f".format(ratio)}:1 below 4.5:1",
                    ratio >= 4.5,
                )
            }
        }
    }

    @Test
    fun `button label on primary passes WCAG AA`() {
        val ratio = ContrastRatio.of(ElderlyPalette.OnPrimary, ElderlyPalette.Primary)
        assertTrue(
            "onPrimary on primary = ${"%.2f".format(ratio)}:1 below 4.5:1",
            ratio >= 4.5,
        )
    }
}
