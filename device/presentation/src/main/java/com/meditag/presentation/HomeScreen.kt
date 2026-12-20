package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthCircleButton
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthIconBadge
import com.meditag.presentation.components.HealthTopBar
import com.meditag.presentation.theme.ElderlyColors
import java.time.LocalDate

/**
 * 首页（iPhone 健康「摘要」页结构）：大标题 + 日期 + 设置圆钮；
 * 两张固定卡整卡可点（录入药品 / 识别药品），底部柔和小提示条。
 */
@Composable
fun HomeScreen(
    onEntry: () -> Unit,
    onRecognize: () -> Unit,
    onOpenSettings: () -> Unit,
    aiConfigured: Boolean = true,
) {
    val dateLabel = remember {
        val today = LocalDate.now()
        val week = when (today.dayOfWeek.value) {
            1 -> "周一"
            2 -> "周二"
            3 -> "周三"
            4 -> "周四"
            5 -> "周五"
            6 -> "周六"
            else -> "周日"
        }
        "${today.monthValue}月${today.dayOfMonth}日 · $week"
    }

    ElderlyScreen {
        HealthTopBar(
            title = "安心药盒",
            subtitle = dateLabel,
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
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HomeActionCard(
                modifier = Modifier.weight(1f),
                badgeColor = MaterialTheme.colorScheme.primary,
                glyph = HealthGlyph.Capsule,
                title = "录入药品",
                subtitle = "拍药盒 6 个面，AI 帮您把药名和有效期填好",
                actionText = "开始录入",
                onClick = onEntry,
            )
            HomeActionCard(
                modifier = Modifier.weight(1f),
                badgeColor = ElderlyColors.Rose,
                glyph = HealthGlyph.Contactless,
                title = "识别药品",
                subtitle = "药盒碰一下手机，马上知道是什么药、还能不能吃",
                actionText = "碰一碰识别",
                onClick = onRecognize,
            )
        }

        if (aiConfigured) {
            HealthBanner(
                text = "先把药录入并贴好标签，以后碰一碰就能查",
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
                icon = Icons.Filled.Info,
            )
        } else {
            HealthBanner(
                text = "还没有填写 AI 密钥，点右上角设置，填好才能拍照识别",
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
    HealthCard(modifier = modifier, onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HealthIconBadge(
                containerColor = badgeColor,
                contentColor = Color.White,
                glyph = glyph,
                badgeSize = 60.dp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = actionText,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = badgeColor,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}
