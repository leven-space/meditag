package com.meditag.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.meditag.presentation.theme.ElderlySizes

/**
 * 紧凑横屏标记：屏幕可用高度 < 480dp（例如 1220×2712@480 手机横屏安全区后约 347dp）。
 * 紧凑模式下页面不滚动、一屏排布，仅压缩留白与冗余文案，字号与 64dp 主操作尺寸不缩。
 */
val LocalElderlyCompact = compositionLocalOf { false }

/** 紧凑模式可用高度（已扣安全区与软键盘）；用于页面按视口换算内容高度。 */
val LocalElderlyViewportHeight = compositionLocalOf { Dp.Unspecified }

/**
 * iPhone 健康风格横屏页面骨架（各页共用）：
 * 1. 安全区：systemBars ∪ displayCutout（扣掉顶部状态栏、底部导航条/手势条与左侧挖孔）；
 * 2. imePadding 键盘避让（配合清单里的 adjustResize）；
 * 3. 紧凑模式（高度 < 480dp）：fillMaxSize 的 Column，不滚动，页面用 weight 吃满剩余高度；
 * 4. 非紧凑模式：顶部对齐、居中收窄到 ContentMaxWidth，保留 verticalScroll 兜底。
 */
@Composable
fun ElderlyScreen(
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.systemBars.union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top + WindowInsetsSides.Bottom),
            )
            .imePadding(),
    ) {
        val viewportHeight = maxHeight
        val compact = viewportHeight < ElderlySizes.COMPACT_HEIGHT_THRESHOLD_DP.dp
        val verticalPadding = if (compact) ElderlySizes.CompactVerticalPadding else ElderlySizes.VerticalPadding
        val spacing = if (compact) ElderlySizes.CompactSpacing else ElderlySizes.Spacing
        CompositionLocalProvider(
            LocalElderlyCompact provides compact,
            LocalElderlyViewportHeight provides viewportHeight,
        ) {
            if (compact) {
                // 紧凑模式：非键盘态内容恰好一屏（不滚动）；软键盘弹出压低视口时
                // 同一列变为可滚动并配合页面聚焦字段自动滚到可视区。
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxSize()
                        .widthIn(max = ElderlySizes.ContentMaxWidth)
                        .verticalScroll(scrollState)
                        .padding(horizontal = ElderlySizes.Padding, vertical = verticalPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing, Alignment.Top),
                    content = content,
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .widthIn(max = ElderlySizes.ContentMaxWidth)
                        .verticalScroll(scrollState)
                        .heightIn(min = viewportHeight)
                        .padding(horizontal = ElderlySizes.Padding, vertical = verticalPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing, Alignment.Top),
                    content = content,
                )
            }
        }
    }
}
