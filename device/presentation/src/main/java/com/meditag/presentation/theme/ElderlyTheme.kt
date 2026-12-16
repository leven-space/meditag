package com.meditag.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 适老化主题常量：字号 ≥24sp、按钮 ≥64dp、高对比度。全局复用，不写魔法数字。 */
object ElderlySizes {
    val BodyText = 24.sp
    val TitleText = 32.sp
    val ButtonHeight = 64.dp
    val FieldHeight = 64.dp
    val Spacing = 20.dp
    val Padding = 24.dp
}

/** 高对比度语义色：过期=红、临期=橙、有效=绿、未知=灰。 */
object ElderlyColors2 {
    val Expired = Color(0xFFB3261E)
    val Expiring = Color(0xFF8A4B00)
    val Valid = Color(0xFF1B5E20)
    val Unknown = Color(0xFF5F6368)
    val Error = Color(0xFFB3261E)
}

private val ElderlyTypography = Typography(
    bodyLarge = TextStyle(fontSize = ElderlySizes.BodyText),
    titleLarge = TextStyle(fontSize = ElderlySizes.TitleText),
)

private val LightColors = lightColorScheme()

@Composable
fun ElderlyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = ElderlyTypography,
        content = content,
    )
}
