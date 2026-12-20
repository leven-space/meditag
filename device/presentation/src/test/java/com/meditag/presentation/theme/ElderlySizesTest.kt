package com.meditag.presentation.theme

import org.junit.Assert.assertTrue
import org.junit.Test

/** 适老化红线守门：字号 ≥24sp、主按钮/输入区/圆形图标钮 ≥64dp（Health 风格重构后不退化）。 */
class ElderlySizesTest {

    @Test
    fun `all reading text sizes stay at or above 24sp`() {
        val sizes = mapOf(
            "BodyText" to ElderlySizes.BodyText.value,
            "CardTitleText" to ElderlySizes.CardTitleText.value,
            "TitleText" to ElderlySizes.TitleText.value,
            "DisplayText" to ElderlySizes.DisplayText.value,
        )
        for ((name, value) in sizes) {
            assertTrue("$name = ${value}sp below 24sp", value >= 24f)
        }
    }

    @Test
    fun `all primary touch targets stay at or above 64dp`() {
        val targets = mapOf(
            "ButtonHeight" to ElderlySizes.ButtonHeight.value,
            "FieldHeight" to ElderlySizes.FieldHeight.value,
            "IconButtonSize" to ElderlySizes.IconButtonSize.value,
        )
        for ((name, value) in targets) {
            assertTrue("$name = ${value}dp below 64dp", value >= 64f)
        }
    }
}
