package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthCircleButton
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthIconBadge
import com.meditag.presentation.components.HealthTopBar
import com.meditag.presentation.components.LocalElderlyCompact
import com.meditag.presentation.theme.ElderlyColors

/**
 * 首页（iPhone 健康「摘要」页结构）：标题 + 设置圆钮 + 两张入口卡 + 一条短提示。
 * 紧凑横屏（如 904×407dp）下不再显示日期副标题，卡片说明收短，整页一屏排布不滚动。
 */
@Composable
fun HomeScreen(
    onEntry: () -> Unit,
    onRecognize: () -> Unit,
    onOpenSettings: () -> Unit,
    aiConfigured: Boolean = true,
) {
    ElderlyScreen {
        // 必须在 ElderlyScreen 内容 lambda 内读取：紧凑标记由外层根据可用高度提供
        val compact = LocalElderlyCompact.current
        HealthTopBar(
            title = "安心药盒",
            trailing = {
                HealthCircleButton(
                    icon = Icons.Filled.Settings,
                    contentDescription = "AI 设置",
                    onClick = onOpenSettings,
                )
            },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
        ) {
            HomeActionCard(
                modifier = Modifier.weight(1f),
                badgeColor = MaterialTheme.colorScheme.primary,
                glyph = HealthGlyph.Capsule,
                title = "录入药品",
                subtitle = "拍药盒，AI 帮您填好药名和有效期",
                actionText = "开始录入",
                onClick = onEntry,
            )
            HomeActionCard(
                modifier = Modifier.weight(1f),
                badgeColor = ElderlyColors.Rose,
                glyph = HealthGlyph.Contactless,
                title = "识别药品",
                subtitle = "药盒碰一下，马上知道是什么药、能不能吃",
                actionText = "碰一碰识别",
                onClick = onRecognize,
            )
        }

        if (aiConfigured) {
            HealthBanner(
                text = "先录入并贴好标签，以后碰一碰就能查",
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
                icon = Icons.Filled.Info,
            )
        } else {
            HealthBanner(
                text = "还没有填写 AI 密钥，点右上角设置填写",
                containerColor = ElderlyColors.ExpiringSoft,
                contentColor = ElderlyColors.OnExpiringSoft,
                icon = Icons.Filled.Info,
            )
        }
    }
}

@Composable
private fun HomeActionCard(
    title: String,
    subtitle: String,
    actionText: String,
    badgeColor: Color,
    glyph: HealthGlyph,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val compact = LocalElderlyCompact.current
    HealthCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = if (compact) {
            PaddingValues(horizontal = 16.dp, vertical = 12.dp)
        } else {
            PaddingValues(20.dp)
        },
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 14.dp),
        ) {
            HealthIconBadge(
                containerColor = badgeColor,
                contentColor = Color.White,
                glyph = glyph,
                badgeSize = if (compact) 52.dp else 60.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    fontSize = if (compact) 28.sp else 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = subtitle,
                    fontSize = 24.sp,
                    lineHeight = if (compact) 28.sp else 30.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = actionText,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = badgeColor,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
