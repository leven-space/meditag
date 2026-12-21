package com.meditag.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.usecase.InventoryItem
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthCircleButton
import com.meditag.presentation.components.HealthErrorCard
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthIconBadge
import com.meditag.presentation.components.HealthLoadingCard
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.HealthTopBar
import com.meditag.presentation.components.LocalElderlyCompact
import com.meditag.presentation.components.expiryStatusVisual
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/**
 * 药箱库存页（「我的药箱」）：一眼看清全部药品、已过期与快到期药品。
 * - 顶部过期/临期告警条 + 状态筛选胶囊（带数量）；
 * - 列表按紧急程度排序：已过期 → 快到期 → 放心用 → 日期不明；
 * - 空态引导去录入药品；读取失败给出可读错误与重试。
 */
@Composable
fun InventoryScreen(
    viewModel: InventoryViewModel,
    onBack: () -> Unit,
    onEntry: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)

    ElderlyScreen {
        val compact = LocalElderlyCompact.current
        HealthTopBar(
            title = "我的药箱",
            subtitle = if (state.summary.total > 0) "共 ${state.summary.total} 种药品" else null,
            onBack = onBack,
            trailing = {
                HealthCircleButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "刷新药箱",
                    onClick = viewModel::refresh,
                )
            },
        )

        when {
            state.loading && state.allItems.isEmpty() -> HealthLoadingCard(text = "正在读取药箱…", compact = compact)

            state.error != null && state.allItems.isEmpty() -> HealthErrorCard(
                title = "药箱读取失败",
                message = state.error.orEmpty(),
                compact = compact,
                onRetry = viewModel::refresh,
            )

            state.allItems.isEmpty() -> EmptyCard(compact = compact, onEntry = onEntry)

            else -> {
                if (state.summary.expired > 0) {
                    HealthBanner(
                        text = "有 ${state.summary.expired} 种药已过期，请勿服用",
                        containerColor = ElderlyColors.ExpiredSoft,
                        contentColor = ElderlyColors.OnExpiredSoft,
                        icon = Icons.Filled.Warning,
                    )
                }
                if (state.summary.expiring > 0) {
                    HealthBanner(
                        text = "有 ${state.summary.expiring} 种药快到期，请优先使用",
                        containerColor = ElderlyColors.ExpiringSoft,
                        contentColor = ElderlyColors.OnExpiringSoft,
                        icon = Icons.Filled.DateRange,
                    )
                }
                if (state.error != null) {
                    HealthBanner(
                        text = state.error.orEmpty(),
                        containerColor = ElderlyColors.UnknownSoft,
                        contentColor = ElderlyColors.OnUnknownSoft,
                        icon = Icons.Filled.Info,
                    )
                }
                FilterRow(state = state, onSelect = viewModel::setFilter)
                if (state.visibleItems.isEmpty()) {
                    HealthCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = if (compact) PaddingValues(16.dp) else PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
                    ) {
                        Text(
                            text = "这个分类里暂时没有药品",
                            fontSize = ElderlySizes.CardTitleText,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        HealthPillButton(
                            text = "查看全部药品",
                            onClick = { viewModel.setFilter(null) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
                    ) {
                        state.visibleItems.forEach { item ->
                            InventoryMedicineCard(item = item, compact = compact)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCard(compact: Boolean, onEntry: () -> Unit) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = if (compact) PaddingValues(16.dp) else PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HealthIconBadge(
                containerColor = ElderlyColors.Valid,
                contentColor = Color.White,
                icon = Icons.AutoMirrored.Filled.List,
                badgeSize = if (compact) 52.dp else 60.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "药箱里还没有药品",
                    fontSize = ElderlySizes.CardTitleText,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "先录入药品并贴好标签，这里就能查到全部药品、过期和临期提醒",
                    fontSize = ElderlySizes.BodyText,
                    lineHeight = 30.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HealthPillButton(
            text = "去录入药品",
            onClick = onEntry,
            glyph = HealthGlyph.Camera,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun FilterRow(
    state: InventoryViewModel.UiState,
    onSelect: (ExpiryStatus?) -> Unit,
) {
    val options = listOf(
        FilterOption(null, "全部", state.summary.total),
        FilterOption(ExpiryStatus.EXPIRED, "已过期", state.summary.expired),
        FilterOption(ExpiryStatus.EXPIRING, "快到期", state.summary.expiring),
        FilterOption(ExpiryStatus.VALID, "放心用", state.summary.valid),
        FilterOption(ExpiryStatus.UNKNOWN, "日期不明", state.summary.unknown),
    )
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        options.forEach { option ->
            val selected = state.filter == option.status
            Surface(
                onClick = { onSelect(option.status) },
                modifier = Modifier.height(ElderlySizes.ButtonHeight),
                shape = CircleShape,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surface
                },
                contentColor = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = option.label,
                        fontSize = ElderlySizes.BodyText,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    )
                    Text(
                        text = option.count.toString(),
                        fontSize = ElderlySizes.BodyText,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun InventoryMedicineCard(item: InventoryItem, compact: Boolean) {
    val visual = expiryStatusVisual(item.status)
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = if (compact) {
            PaddingValues(horizontal = 16.dp, vertical = 12.dp)
        } else {
            PaddingValues(16.dp)
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
        ) {
            HealthIconBadge(
                containerColor = visual.solid,
                contentColor = Color.White,
                icon = visual.icon,
                badgeSize = if (compact) 48.dp else 56.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.medicine.name,
                    fontSize = if (compact) 28.sp else ElderlySizes.CardTitleText,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val details = listOfNotNull(
                    item.medicine.spec?.takeIf { it.isNotBlank() },
                    item.medicine.producer?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (details.isNotEmpty()) {
                    Text(
                        text = details,
                        fontSize = ElderlySizes.BodyText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "有效期至 ${item.medicine.expiryDate ?: "不清楚"}",
                        fontSize = ElderlySizes.BodyText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        color = visual.soft,
                        shape = CircleShape,
                        tonalElevation = 0.dp,
                    ) {
                        Text(
                            text = visual.shortLabel,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                            fontSize = ElderlySizes.BodyText,
                            fontWeight = FontWeight.SemiBold,
                            color = visual.onSoft,
                        )
                    }
                }
            }
        }
    }
}

private data class FilterOption(
    val status: ExpiryStatus?,
    val label: String,
    val count: Int,
)
