package com.meditag.presentation

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Pack
import com.meditag.domain.usecase.InventoryGroupItem
import com.meditag.domain.usecase.InventoryPackItem
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthCircleButton
import com.meditag.presentation.components.HealthErrorCard
import com.meditag.presentation.components.HealthFormRow
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthIconBadge
import com.meditag.presentation.components.HealthLoadingCard
import com.meditag.presentation.components.HealthOverlayPanel
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.HealthTopBar
import com.meditag.presentation.components.LocalElderlyCompact
import com.meditag.presentation.components.expiryStatusVisual
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 药箱库存页（「我的药箱」）：一眼看清全部药品、已过期与快到期药品。
 * - 顶部过期/临期告警条 + 状态筛选胶囊 + 搜索（药名/规格/厂家/追溯码）；
 * - 列表按药组卡片展示「×N 盒 + 最紧急效期」，按紧急程度排序；
 * - 详情列出该药每个批次（盒）及「已贴 X/Y 板」：查看入库照片、编辑字段、删某一盒、单板补写/重写 NFC 标签；
 * - 空态引导去录入药品；读取失败给出可读错误与重试。
 */
@Composable
fun InventoryScreen(
    viewModel: InventoryViewModel,
    onBack: () -> Unit,
    onEntry: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler {
        if (state.selected != null) viewModel.closeDetail() else onBack()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ElderlyScreen {
            val compact = LocalElderlyCompact.current
            HealthTopBar(
                title = "我的药箱",
                subtitle = if (state.summary.total > 0) "共 ${state.summary.total} 种药品" else null,
                onBack = { if (state.selected != null) viewModel.closeDetail() else onBack() },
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
                    state.listMessage?.let {
                        HealthBanner(
                            text = it,
                            containerColor = ElderlyColors.ValidSoft,
                            contentColor = ElderlyColors.OnValidSoft,
                            icon = Icons.Filled.CheckCircle,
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
                    HealthCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        HealthFormRow(
                            label = "搜索",
                            value = state.query,
                            onValueChange = viewModel::setQuery,
                            placeholder = "输入药名、规格、厂家或追溯码",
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
                                text = if (state.query.isNotBlank()) "没有找到匹配的药品" else "这个分类里暂时没有药品",
                                fontSize = ElderlySizes.CardTitleText,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            HealthPillButton(
                                text = if (state.query.isNotBlank()) "清空搜索" else "查看全部药品",
                                onClick = {
                                    if (state.query.isNotBlank()) viewModel.setQuery("")
                                    viewModel.setFilter(null)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)) {
                            state.visibleItems.forEach { item ->
                                InventoryMedicineCard(
                                    item = item,
                                    compact = compact,
                                    onClick = { viewModel.openDetail(item.drug.id) },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.selected != null) {
            MedicineDetailOverlay(state = state, viewModel = viewModel)
        }
    }
}

@Composable
private fun MedicineDetailOverlay(
    state: InventoryViewModel.UiState,
    viewModel: InventoryViewModel,
) {
    val group = state.selected ?: return
    HealthOverlayPanel(
        title = "药品详情",
        onClose = viewModel::closeDetail,
        footer = {
            when {
                state.editing -> {
                    HealthPillButton(
                        text = "取消",
                        onClick = viewModel::cancelEdit,
                        enabled = !state.busy,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    HealthPillButton(
                        text = if (state.busy) "正在保存…" else "保存修改",
                        onClick = viewModel::saveEdit,
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f),
                    )
                }

                state.confirmDeletePackId != null -> {
                    HealthPillButton(
                        text = "取消",
                        onClick = viewModel::cancelDelete,
                        enabled = !state.busy,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    HealthPillButton(
                        text = if (state.busy) "正在删除…" else "确认删除",
                        onClick = viewModel::confirmDelete,
                        enabled = !state.busy,
                        containerColor = ElderlyColors.Expired,
                        contentColor = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                }

                else -> HealthPillButton(
                    text = "返回药箱",
                    onClick = viewModel::closeDetail,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) {
        if (state.editing) {
            EditForm(state = state, viewModel = viewModel)
            return@HealthOverlayPanel
        }
        val visual = expiryStatusVisual(group.status)
        HealthBanner(
            text = "共 ${group.packCount} 盒 · 已贴 ${group.boundBoardCount}/${group.boardCount} 板",
            containerColor = visual.soft,
            contentColor = visual.onSoft,
            icon = visual.icon,
        )
        state.detailMessage?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ValidSoft,
                contentColor = ElderlyColors.OnValidSoft,
                icon = Icons.Filled.CheckCircle,
            )
        }
        state.tagWriteMessage?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ValidSoft,
                contentColor = ElderlyColors.OnValidSoft,
                icon = Icons.Filled.CheckCircle,
            )
        }
        state.awaitingTagWrite.takeIf { it }?.let {
            val boardLabel = state.writingBoard?.let { board ->
                val pack = state.writingPack
                val total = pack?.boards?.size ?: 0
                "第 ${board.index}/$total 板"
            } ?: "标签"
            HealthBanner(
                text = "请把${boardLabel}标签靠近手机背面…",
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
                glyph = HealthGlyph.Contactless,
            )
            HealthPillButton(
                text = "取消写标签",
                onClick = viewModel::cancelTagWrite,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        state.detailError?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ExpiredSoft,
                contentColor = ElderlyColors.OnExpiredSoft,
                icon = Icons.Filled.Warning,
            )
        }
        state.tagWriteError?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ExpiredSoft,
                contentColor = ElderlyColors.OnExpiredSoft,
                icon = Icons.Filled.Warning,
            )
        }
        if (state.confirmDeletePackId != null) {
            HealthBanner(
                text = "再点一次「确认删除」将永久删除这一盒及其入库照片，药板标签绑定也会清除",
                containerColor = ElderlyColors.ExpiredSoft,
                contentColor = ElderlyColors.OnExpiredSoft,
                icon = Icons.Filled.Warning,
            )
        }

        HealthCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = group.drug.name,
                fontSize = ElderlySizes.CardTitleText,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            DetailRow("规格", group.drug.spec)
            DetailRow("生产厂家", group.drug.producer)
            DetailRow("药箱存量", "${group.packCount} 盒 · ${group.boardCount} 板（已贴 ${group.boundBoardCount} 板）")
        }

        group.packs.forEachIndexed { index, packItem ->
            PackDetailCard(
                index = index + 1,
                item = packItem,
                state = state,
                viewModel = viewModel,
                photos = state.photosByPackId[packItem.pack.id].orEmpty(),
            )
        }
    }
}

@Composable
private fun PackDetailCard(
    index: Int,
    item: InventoryPackItem,
    state: InventoryViewModel.UiState,
    viewModel: InventoryViewModel,
    photos: List<String>,
) {
    val pack = item.pack
    val visual = expiryStatusVisual(item.status)
    val isAskingBoardCount = state.askingBoardCountPackId == pack.id
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "第 $index 盒",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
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
        DetailRow("生产日期", pack.productionDate)
        DetailRow("有效期至", pack.expiryDate)
        DetailRow("追溯码", pack.traceCode)
        DetailRow(
            label = "药板标签",
            value = if (pack.boards.isEmpty()) {
                "尚未生成药板"
            } else {
                "已贴 ${pack.boundBoardCount}/${pack.boards.size} 板"
            },
        )

        if (state.photosLoading && photos.isEmpty()) {
            Text(
                text = "正在读取照片…",
                fontSize = ElderlySizes.BodyText,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (photos.isNotEmpty()) {
            Text(
                text = "入库照片",
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                photos.forEachIndexed { photoIndex, path ->
                    DetailPhotoThumb(path = path, index = photoIndex + 1)
                }
            }
        }

        if (pack.boards.isNotEmpty()) {
            pack.boards.forEach { board ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "第 ${board.index} 板 · " + if (board.bound) "已贴（${board.nfcUid}）" else "未贴标签",
                        fontSize = ElderlySizes.BodyText,
                        fontWeight = FontWeight.Medium,
                        color = if (board.bound) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f),
                    )
                    HealthPillButton(
                        text = if (board.bound) "重写标签" else "补写标签",
                        onClick = { viewModel.startBoardTagWrite(pack.id, board.id) },
                        enabled = !state.busy && !state.awaitingTagWrite,
                        glyph = HealthGlyph.Tag,
                    )
                }
            }
        }

        if (isAskingBoardCount) {
            BoardCountPrompt(state = state, viewModel = viewModel)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (pack.boards.isEmpty() && !isAskingBoardCount) {
                HealthPillButton(
                    text = "写标签",
                    onClick = { viewModel.requestPackTagWrite(pack.id) },
                    enabled = !state.busy && !state.awaitingTagWrite,
                    glyph = HealthGlyph.Tag,
                    modifier = Modifier.weight(1f),
                )
            }
            HealthPillButton(
                text = "编辑",
                onClick = { viewModel.startEdit(pack.id) },
                enabled = !state.busy && !state.awaitingTagWrite,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            HealthPillButton(
                text = "删除这一盒",
                onClick = { viewModel.requestDelete(pack.id) },
                enabled = !state.busy && !state.awaitingTagWrite,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = ElderlyColors.Expired,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BoardCountPrompt(
    state: InventoryViewModel.UiState,
    viewModel: InventoryViewModel,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "这盒有几板药？",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HealthPillButton(
                text = "－",
                onClick = { viewModel.adjustBoardCountInput(-1) },
                enabled = state.boardCountInput > 1 && !state.busy,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${state.boardCountInput} 板",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(96.dp),
            )
            HealthPillButton(
                text = "＋",
                onClick = { viewModel.adjustBoardCountInput(1) },
                enabled = state.boardCountInput < Pack.MAX_BOARDS && !state.busy,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HealthPillButton(
                text = "取消",
                onClick = viewModel::cancelBoardCountPrompt,
                enabled = !state.busy,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            HealthPillButton(
                text = if (state.busy) "正在准备…" else "生成药板并写标签",
                onClick = viewModel::confirmBoardCountAndWrite,
                enabled = !state.busy,
                glyph = HealthGlyph.Tag,
                modifier = Modifier.weight(1.4f),
            )
        }
    }
}

@Composable
private fun EditForm(state: InventoryViewModel.UiState, viewModel: InventoryViewModel) {
    val draft = state.draft
    state.detailError?.let {
        HealthBanner(
            text = it,
            containerColor = ElderlyColors.ExpiredSoft,
            contentColor = ElderlyColors.OnExpiredSoft,
            icon = Icons.Filled.Warning,
        )
    }
    Text(
        text = "药名、规格、厂家属于同一药组，修改后会影响这种药的所有盒。",
        fontSize = ElderlySizes.BodyText,
        lineHeight = 30.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    HealthFormRow(
        label = "药品名称",
        value = draft.name,
        onValueChange = { viewModel.updateDraft(draft.copy(name = it)) },
        placeholder = "例如 阿托伐他汀",
    )
    HealthFormRow(
        label = "规格",
        value = draft.spec,
        onValueChange = { viewModel.updateDraft(draft.copy(spec = it)) },
        placeholder = "如 20mg",
    )
    HealthFormRow(
        label = "生产厂家",
        value = draft.producer,
        onValueChange = { viewModel.updateDraft(draft.copy(producer = it)) },
        placeholder = "如 辉瑞制药",
    )
    HealthFormRow(
        label = "生产日期",
        value = draft.productionDate,
        onValueChange = { viewModel.updateDraft(draft.copy(productionDate = it)) },
        placeholder = "如 2025-03",
    )
    HealthFormRow(
        label = "有效期至",
        value = draft.expiryDate,
        onValueChange = { viewModel.updateDraft(draft.copy(expiryDate = it)) },
        placeholder = "如 2027-03",
    )
    HealthFormRow(
        label = "追溯码",
        value = draft.traceCode,
        onValueChange = { viewModel.updateDraft(draft.copy(traceCode = it)) },
        placeholder = "可选，包装上的条码/追溯码",
    )
    Text(
        text = "日期格式：2025-03 或 2025-03-15；留空表示不清楚。",
        fontSize = ElderlySizes.BodyText,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DetailRow(label: String, value: String?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            fontSize = ElderlySizes.BodyText,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp),
        )
        Text(
            text = value?.takeIf { it.isNotBlank() } ?: "未填写",
            fontSize = ElderlySizes.BodyText,
            lineHeight = 30.sp,
            color = if (value.isNullOrBlank()) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DetailPhotoThumb(path: String, index: Int) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = path) {
        value = withContext(Dispatchers.Default) { decodePhoto(path) }
    }
    Column(
        modifier = Modifier.width(176.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .clip(RoundedCornerShape(ElderlySizes.ControlRadius))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!,
                    contentDescription = "照片 $index",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = "照片 $index",
                    fontSize = ElderlySizes.BodyText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = "照片 $index",
            fontSize = ElderlySizes.BodyText,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun decodePhoto(path: String, targetPx: Int = 320): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while (bounds.outWidth / sample > targetPx || bounds.outHeight / sample > targetPx) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(path, options)?.asImageBitmap()
    }
}.getOrNull()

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
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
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
private fun InventoryMedicineCard(item: InventoryGroupItem, compact: Boolean, onClick: () -> Unit) {
    val visual = expiryStatusVisual(item.status)
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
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
                    text = item.drug.name,
                    fontSize = if (compact) 28.sp else ElderlySizes.CardTitleText,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val details = listOfNotNull(
                    item.drug.spec?.takeIf { it.isNotBlank() },
                    item.drug.producer?.takeIf { it.isNotBlank() },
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
                        text = "×${item.packCount} 盒 · 最紧急效期 ${item.mostUrgentExpiryDate ?: "不清楚"}",
                        fontSize = ElderlySizes.BodyText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
