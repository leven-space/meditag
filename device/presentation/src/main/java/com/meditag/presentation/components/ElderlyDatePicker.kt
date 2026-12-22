package com.meditag.presentation.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/**
 * 适老日期表单行：保留文本手输（yyyy-MM 或 yyyy-MM-dd），尾部日历按钮打开大格日期选择器。
 * 录入表单、库存编辑、识别结果内联编辑三处共用，保证日期口径与交互一致。
 */
@Composable
fun ElderlyDateFormRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "如 2027-03",
    dense: Boolean = false,
    onFocus: (() -> Unit)? = null,
) {
    var showPicker by remember { mutableStateOf(false) }
    HealthFormRow(
        label = label,
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = placeholder,
        dense = dense,
        onFocus = onFocus,
        fieldHeight = if (dense) 56.dp else ElderlySizes.FieldHeight,
        trailing = {
            Box(
                modifier = Modifier
                    .size(ElderlySizes.IconButtonSize.coerceAtMost(56.dp))
                    .clip(CircleShape)
                    .clickable(onClickLabel = "选择日期") { showPicker = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.DateRange,
                    contentDescription = "选择日期",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
        },
    )
    if (showPicker) {
        ElderlyDatePickerDialog(
            initial = value,
            onDismiss = { showPicker = false },
            onConfirm = { selected ->
                onValueChange(selected)
                showPicker = false
            },
        )
    }
}

/**
 * 大格日期选择弹窗：默认按「年 + 12 个月份大按钮」选择有效期（药品效期通常只到月），
 * 另提供「选具体日期」进入 Material3 日历选择精确到日；支持清除已填日期。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ElderlyDatePickerDialog(
    initial: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val parsed = remember(initial) { parseDate(initial) }
    var year by remember { mutableIntStateOf(parsed?.year ?: YearMonth.now().year) }
    var showDayPicker by remember { mutableStateOf(false) }

    if (showDayPicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = parsed?.day?.atStartOfDay(ZoneId.systemDefault())
                ?.toInstant()?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDayPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = datePickerState.selectedDateMillis
                        if (millis != null) {
                            val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
                            onConfirm(date.toString())
                        }
                        showDayPicker = false
                    },
                ) { Text("确定", fontSize = ElderlySizes.BodyText) }
            },
            dismissButton = {
                TextButton(onClick = { showDayPicker = false }) {
                    Text("取消", fontSize = ElderlySizes.BodyText)
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
        return
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(ElderlySizes.CardRadius),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            // 横屏矮高度下整窗可滚动兜底；月份用 4 列 × 3 行，保证 10–12 月与操作行首屏可见。
            Column(
                modifier = Modifier
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "选择日期",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { year -= 1 },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "上一年",
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = "$year 年",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { year += 1 },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "下一年",
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                val months = (1..12).toList()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    months.chunked(4).forEach { rowMonths ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowMonths.forEach { month ->
                                val selected = parsed?.year == year && parsed.monthValue == month
                                MonthButton(
                                    label = "${month}月",
                                    selected = selected,
                                    onClick = {
                                        onConfirm(String.format(Locale.US, "%04d-%02d", year, month))
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(
                        onClick = { showDayPicker = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("选日期", fontSize = 22.sp, maxLines = 1)
                    }
                    if (!initial.isNullOrBlank()) {
                        TextButton(
                            onClick = { onConfirm("") },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("清除", fontSize = 22.sp, maxLines = 1, color = ElderlyColors.Expired)
                        }
                    }
                    TextButton(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("取消", fontSize = 22.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthButton(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(ElderlySizes.ControlRadius),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = ElderlySizes.BodyText,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private data class ParsedDate(val year: Int, val monthValue: Int, val day: LocalDate?)

/** 解析 yyyy-MM 或 yyyy-MM-dd；非法/空返回 null（选择器默认定位到当前年月）。 */
private fun parseDate(raw: String?): ParsedDate? {
    val value = raw?.trim().orEmpty()
    val monthMatch = MONTH_REGEX.matchEntire(value) ?: return null
    val year = monthMatch.groupValues[1].toIntOrNull() ?: return null
    val month = monthMatch.groupValues[2].toIntOrNull() ?: return null
    if (month !in 1..12) return null
    val day = runCatching { LocalDate.parse(value) }.getOrNull()
    return ParsedDate(year, month, day)
}

private val MONTH_REGEX = Regex("(\\d{4})-(\\d{2})(?:-\\d{2})?")
