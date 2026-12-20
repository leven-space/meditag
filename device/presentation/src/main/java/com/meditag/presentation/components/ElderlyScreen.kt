package com.meditag.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.meditag.presentation.theme.ElderlySizes

/**
 * iPhone 健康风格横屏页面骨架（四页共用）：
 * 1. 系统栏/刘海安全区内边距；
 * 2. imePadding 键盘避让（配合清单里的 adjustResize）；
 * 3. 滚动兜底：小高度横屏内容超过一屏时可滑动，不裁切主按钮；
 * 4. 内容顶部对齐、居中收窄到 ContentMaxWidth，保持 iOS 大标题页的阅读起点一致。
 */
@Composable
fun ElderlyScreen(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
            )
            .imePadding(),
    ) {
        val viewportHeight = maxHeight
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .widthIn(max = ElderlySizes.ContentMaxWidth)
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight)
                .padding(horizontal = ElderlySizes.Padding, vertical = ElderlySizes.VerticalPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing, Alignment.Top),
            content = content,
        )
    }
}
