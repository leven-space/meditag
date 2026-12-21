package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.model.ExpiryStatus
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthErrorCard
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthGlyphIcon
import com.meditag.presentation.components.HealthLoadingCard
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.HealthRing
import com.meditag.presentation.components.HealthTopBar
import com.meditag.presentation.components.LocalElderlyCompact
import com.meditag.presentation.components.expiryStatusVisual
import com.meditag.presentation.theme.ElderlyColors

/**
 * 识别页（iPhone 健康「指标详情」结构）：
 * 左卡用状态色圆环 + 大号药名 + 语义条表达「能不能吃」；
 * 右栏放朗读状态与两个 64dp 胶囊按钮。碰一碰后零点击自动语音播报。
 * 紧凑横屏：圆环 92dp、去掉常驻说明（仅朗读中/语音异常才显示提示条），整页不滚动。
 */
@Composable
fun RecognitionScreen(
    viewModel: RecognitionViewModel,
    currentTagContent: () -> String?,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    ElderlyScreen {
        // 必须在 ElderlyScreen 内容 lambda 内读取：紧凑标记由外层根据可用高度提供
        val compact = LocalElderlyCompact.current
        HealthTopBar(title = "识别结果", onBack = onBack)

        when {
            state.loading -> HealthLoadingCard(text = "正在读取药品信息…", compact = compact)

            state.error != null -> HealthErrorCard(
                title = "读取失败",
                message = state.error.orEmpty(),
                compact = compact,
                onRetry = { currentTagContent()?.let(viewModel::retry) },
            )

            state.medicineName != null -> ResultContent(
                medicineName = state.medicineName.orEmpty(),
                expiryDate = state.expiryDate,
                status = state.status,
                announcing = state.announcing,
                speechError = state.speechError,
                compact = compact,
                onReplay = viewModel::replaySpeech,
                onBack = onBack,
            )

            else -> EmptyCard(compact)
        }
    }
}

@Composable
private fun EmptyCard(compact: Boolean) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = if (compact) PaddingValues(16.dp) else PaddingValues(20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 24.dp),
        ) {
            HealthRing(
                color = ElderlyColors.Rose,
                ringSize = if (compact) 92.dp else 116.dp,
                strokeWidth = if (compact) 12.dp else 14.dp,
                trackColor = ElderlyColors.RoseSoft,
            ) {
                HealthGlyphIcon(HealthGlyph.Contactless, ElderlyColors.Rose, size = if (compact) 38.dp else 46.dp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "请把贴有标签的药品靠近手机",
                    fontSize = if (compact) 30.sp else 34.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = if (compact) 38.sp else 42.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "碰一下就会自动念出药名、有效期和能不能吃",
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ResultContent(
    medicineName: String,
    expiryDate: String?,
    status: ExpiryStatus,
    announcing: Boolean,
    speechError: String?,
    compact: Boolean,
    onReplay: () -> Unit,
    onBack: () -> Unit,
) {
    val visual = expiryStatusVisual(status)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        HealthCard(
            modifier = Modifier.weight(1.08f),
            contentPadding = if (compact) PaddingValues(16.dp) else PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 18.dp),
            ) {
                HealthRing(
                    color = visual.solid,
                    ringSize = if (compact) 92.dp else 112.dp,
                    strokeWidth = if (compact) 12.dp else 14.dp,
                    trackColor = visual.soft,
                ) {
                    Icon(
                        imageVector = visual.icon,
                        contentDescription = null,
                        tint = visual.solid,
                        modifier = Modifier.size(if (compact) 38.dp else 44.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
                ) {
                    Text(
                        text = medicineName,
                        fontSize = if (compact) 34.sp else 40.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = if (compact) 40.sp else 46.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DateRange,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            text = "有效期至 ${expiryDate ?: "不清楚"}",
                            fontSize = 24.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            HealthBanner(
                text = visual.longLabel,
                containerColor = visual.soft,
                contentColor = visual.onSoft,
                icon = visual.icon,
            )
        }

        Column(
            modifier = Modifier.weight(0.92f),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
        ) {
            val showIdleHint = !compact && speechError == null && !announcing
            when {
                speechError != null -> HealthBanner(
                    text = speechError,
                    containerColor = ElderlyColors.UnknownSoft,
                    contentColor = ElderlyColors.OnUnknownSoft,
                    icon = Icons.Filled.Info,
                )

                announcing -> HealthBanner(
                    text = "正在为您朗读…",
                    containerColor = ElderlyColors.PrimarySoft,
                    contentColor = ElderlyColors.OnPrimarySoft,
                    glyph = HealthGlyph.Speaker,
                )

                showIdleHint -> HealthBanner(
                    text = "碰一下自动朗读药名、有效期和能不能吃",
                    containerColor = ElderlyColors.PrimarySoft,
                    contentColor = ElderlyColors.OnPrimarySoft,
                    glyph = HealthGlyph.Speaker,
                )
            }
            HealthPillButton(
                text = "再听一遍",
                onClick = onReplay,
                glyph = HealthGlyph.Speaker,
                modifier = Modifier.fillMaxWidth(),
            )
            HealthPillButton(
                text = "返回主页",
                onClick = onBack,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
