package com.meditag.presentation

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.meditag.presentation.components.ElderlyDateFormRow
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
        when {
            // 照片查看器盖在详情之上：返回先关查看器，再关详情，最后退出页面
            state.photoViewerPath != null -> viewModel.closePhotoViewer()
            state.selected != null -> viewModel.closeDetail()
            else -> onBack()
        }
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
                            dense = compact,
                            fieldHeight = if (compact) 56.dp else ElderlySizes.FieldHeight,
                        )
                    }
                    FilterRow(state = state, compact = compact, onSelect = viewModel::setFilter)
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
                                    onQuickEdit = { viewModel.quickEdit(item.drug.id) },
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

        if (state.photoViewerPath != null) {
            PhotoViewerOverlay(state = state, viewModel = viewModel)
        }
    }
}

/**
 * 入库照片全屏查看器：大图画览 + 设为封面（移到列表首位）+ 两步确认删除。
 * 删除/设封面成功后由 ViewModel 刷新照片列表；删除成功查看器自动关闭。
 */
@Composable
private fun PhotoViewerOverlay(
    state: InventoryViewModel.UiState,
    viewModel: InventoryViewModel,
) {
    val packId = state.photoViewerPackId ?: return
    val path = state.photoViewerPath ?: return
    val photos = state.photosByPackId[packId].orEmpty()
    val photoIndex = photos.indexOfFirst { it.relativePath == path }
    val isCover = photoIndex == 0
    val photoLabel = state.selected?.packs
        ?.firstOrNull { it.pack.id == packId }
        ?.pack?.photos?.firstOrNull { it.relativePath == path }
        ?.label
    var confirmDelete by remember(path) { mutableStateOf(false) }
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = path) {
        value = withContext(Dispatchers.Default) { decodePhoto(path, targetPx = 1280) }
    }

    HealthOverlayPanel(
        title = when {
            isCover -> "封面照片"
            photoIndex >= 0 -> "入库照片 ${photoIndex + 1}"
            else -> "入库照片"
        },
        onClose = viewModel::closePhotoViewer,
        footer = {
            if (confirmDelete) {
                HealthPillButton(
                    text = "取消",
                    onClick = { confirmDelete = false },
                    enabled = !state.photoBusy,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                HealthPillButton(
                    text = if (state.photoBusy) "正在删除…" else "确认删除",
                    onClick = viewModel::deleteViewedPhoto,
                    enabled = !state.photoBusy,
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    modifier = Modifier.weight(1f),
                )
            } else {
                if (!isCover) {
                    HealthPillButton(
                        text = "设为封面",
                        onClick = viewModel::setViewedPhotoCover,
                        enabled = !state.photoBusy,
                        modifier = Modifier.weight(1f),
                    )
                }
                HealthPillButton(
                    text = "删除这张",
                    onClick = { confirmDelete = true },
                    enabled = !state.photoBusy,
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    modifier = Modifier.weight(1f),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .clip(RoundedCornerShape(ElderlySizes.CardRadius))
                    .background(Color(0xFF111418)),
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap!!,
                        contentDescription = photoLabel ?: "入库照片",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = "照片加载中…",
                        fontSize = ElderlySizes.BodyText,
                        color = Color.White,
                    )
                }
            }
            Text(
                text = photoLabel?.takeIf { it.isNotBlank() } ?: "识别时拍摄的药品照片",
                fontSize = ElderlySizes.BodyText,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isCover) {
                HealthBanner(
                    text = "这张是药箱列表展示的封面照片",
                    containerColor = ElderlyColors.ValidSoft,
                    contentColor = ElderlyColors.OnValidSoft,
                    icon = Icons.Filled.Star,
                )
            }
            state.detailMessage?.let {
                HealthBanner(
                    text = it,
                    containerColor = ElderlyColors.ValidSoft,
                    contentColor = ElderlyColors.OnValidSoft,
                    icon = Icons.Filled.CheckCircle,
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

                state.awaitingTagWrite -> HealthPillButton(
                    text = "取消写标签",
                    onClick = viewModel::cancelTagWrite,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )

                state.askingBoardCountPackId != null -> {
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

                state.selectedPackItem != null -> {
                    val packItem = state.selectedPackItem!!
                    if (packItem.pack.boards.isEmpty()) {
                        HealthPillButton(
                            text = "写标签",
                            onClick = { viewModel.requestPackTagWrite(packItem.pack.id) },
                            enabled = !state.busy && !state.awaitingTagWrite,
                            glyph = HealthGlyph.Tag,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HealthPillButton(
                        text = "编辑",
                        onClick = { viewModel.startEdit(packItem.pack.id) },
                        enabled = !state.busy && !state.awaitingTagWrite,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    HealthPillButton(
                        text = "删除",
                        onClick = { viewModel.requestDelete(packItem.pack.id) },
                        enabled = !state.busy && !state.awaitingTagWrite,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = ElderlyColors.Expired,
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
        sideContent = { DetailSidePane(state = state, viewModel = viewModel, group = group) },
    ) {
        GroupSummaryCard(group = group)
        group.packs.forEachIndexed { index, item ->
            PackSelectRow(
                index = index + 1,
                item = item,
                selected = state.selectedPackItem?.pack?.id == item.pack.id,
                onClick = { viewModel.selectPack(item.pack.id) },
            )
        }
    }
}

/** 左栏：药组公共信息（药名/规格/厂家/存量）。 */
@Composable
private fun GroupSummaryCard(group: InventoryGroupItem) {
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
}

/** 左栏批次选择行：第 N 盒 + 效期 + 状态胶囊，选中态用主色软底。 */
@Composable
private fun PackSelectRow(
    index: Int,
    item: InventoryPackItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val visual = expiryStatusVisual(item.status)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ElderlySizes.CardRadius),
        color = if (selected) ElderlyColors.PrimarySoft else MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = if (selected) 0.dp else 2.dp,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else ElderlyColors.CardBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "第 $index 盒",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = item.pack.expiryDate?.takeIf { it.isNotBlank() } ?: "效期不明",
                fontSize = ElderlySizes.BodyText,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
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

/** 右栏：编辑表单，或选中批次的详情/照片/药板操作与各类提示。 */
@Composable
private fun DetailSidePane(
    state: InventoryViewModel.UiState,
    viewModel: InventoryViewModel,
    group: InventoryGroupItem,
) {
    if (state.editing) {
        EditForm(state = state, viewModel = viewModel)
        return
    }
    val packItem = state.selectedPackItem ?: return
    val index = group.packs.indexOfFirst { it.pack.id == packItem.pack.id } + 1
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
    if (state.rewritePromptPackId == packItem.pack.id && !state.awaitingTagWrite) {
        val boundCount = packItem.pack.boards.count { it.bound }
        HealthBanner(
            text = "信息已修改，已贴的 $boundCount 张标签还是旧内容，建议逐板重写",
            containerColor = ElderlyColors.ExpiringSoft,
            contentColor = ElderlyColors.OnExpiringSoft,
            icon = Icons.Filled.Info,
        )
        HealthPillButton(
            text = "逐个重写标签",
            onClick = { viewModel.startRewriteQueue(packItem.pack.id) },
            glyph = HealthGlyph.Tag,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    PackDetailCard(
        index = index,
        item = packItem,
        state = state,
        viewModel = viewModel,
        photos = state.photosByPackId[packItem.pack.id].orEmpty(),
    )
}

@Composable
private fun PackDetailCard(
    index: Int,
    item: InventoryPackItem,
    state: InventoryViewModel.UiState,
    viewModel: InventoryViewModel,
    photos: List<InventoryPhoto>,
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
                text = "入库照片（点照片可放大、设封面或删除）",
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                photos.forEachIndexed { photoIndex, photo ->
                    DetailPhotoThumb(
                        photo = photo,
                        index = photoIndex + 1,
                        isCover = photoIndex == 0,
                        onClick = { viewModel.openPhotoViewer(pack.id, photo.relativePath) },
                    )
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
        // 该盒的「写标签/编辑/删除」主操作已上移到弹层固定底栏，保证矮横屏不被滚动区裁掉。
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
        // 取消/确认操作固定在弹层底栏，避免横屏矮高度下被截断。
    }
}

@Composable
private fun EditForm(state: InventoryViewModel.UiState, viewModel: InventoryViewModel) {
    val draft = state.draft
    val compact = LocalElderlyCompact.current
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
        fontSize = if (compact) 22.sp else ElderlySizes.BodyText,
        lineHeight = if (compact) 26.sp else 30.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    HealthFormRow(
        label = "药品名称",
        value = draft.name,
        onValueChange = { viewModel.updateDraft(draft.copy(name = it)) },
        placeholder = "例如 阿托伐他汀",
        dense = compact,
        fieldHeight = if (compact) 56.dp else ElderlySizes.FieldHeight,
    )
    // 效期是药箱页最高频修改项，紧跟药名之后，避免快捷编辑进入后还要滚动寻找
    ElderlyDateFormRow(
        label = "有效期至",
        value = draft.expiryDate,
        onValueChange = { viewModel.updateDraft(draft.copy(expiryDate = it)) },
        placeholder = "如 2027-03",
        dense = compact,
    )
    ElderlyDateFormRow(
        label = "生产日期",
        value = draft.productionDate,
        onValueChange = { viewModel.updateDraft(draft.copy(productionDate = it)) },
        placeholder = "如 2025-03",
        dense = compact,
    )
    HealthFormRow(
        label = "规格",
        value = draft.spec,
        onValueChange = { viewModel.updateDraft(draft.copy(spec = it)) },
        placeholder = "如 20mg",
        dense = compact,
        fieldHeight = if (compact) 56.dp else ElderlySizes.FieldHeight,
    )
    HealthFormRow(
        label = "生产厂家",
        value = draft.producer,
        onValueChange = { viewModel.updateDraft(draft.copy(producer = it)) },
        placeholder = "如 辉瑞制药",
        dense = compact,
        fieldHeight = if (compact) 56.dp else ElderlySizes.FieldHeight,
    )
    HealthFormRow(
        label = "追溯码",
        value = draft.traceCode,
        onValueChange = { viewModel.updateDraft(draft.copy(traceCode = it)) },
        placeholder = "可选，包装上的条码/追溯码",
        dense = compact,
        fieldHeight = if (compact) 56.dp else ElderlySizes.FieldHeight,
    )
    Text(
        text = "日期格式：2025-03 或 2025-03-15；留空表示不清楚。",
        fontSize = if (compact) 22.sp else ElderlySizes.BodyText,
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
private fun DetailPhotoThumb(
    photo: InventoryPhoto,
    index: Int,
    isCover: Boolean,
    onClick: () -> Unit,
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = photo.absolutePath) {
        value = withContext(Dispatchers.Default) { decodePhoto(photo.absolutePath) }
    }
    Column(
        modifier = Modifier
            .width(176.dp)
            .clickable(onClick = onClick),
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
                    contentDescription = "照片 $index，点击管理",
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
            if (isCover) {
                Surface(
                    color = ElderlyColors.Recognize,
                    shape = RoundedCornerShape(bottomEnd = ElderlySizes.ControlRadius),
                    modifier = Modifier.align(Alignment.TopStart),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "封面",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                }
            }
        }
        Text(
            text = if (isCover) "封面照片" else "照片 $index",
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
    compact: Boolean,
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
                modifier = Modifier.height(if (compact) 52.dp else ElderlySizes.ButtonHeight),
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                border = if (selected) null else BorderStroke(1.dp, ElderlyColors.CardBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = if (compact) 14.dp else 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = option.label,
                        fontSize = if (compact) 24.sp else ElderlySizes.BodyText,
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
private fun InventoryMedicineCard(
    item: InventoryGroupItem,
    compact: Boolean,
    onClick: () -> Unit,
    onQuickEdit: () -> Unit,
) {
    val visual = expiryStatusVisual(item.status)
    Box(modifier = Modifier.fillMaxWidth()) {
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
                    // 效期胶囊即快捷编辑入口：点一下直接进入最紧急一盒的效期/信息修改
                    Surface(
                        onClick = onQuickEdit,
                        color = visual.soft,
                        shape = CircleShape,
                        tonalElevation = 0.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = visual.shortLabel,
                                fontSize = ElderlySizes.BodyText,
                                fontWeight = FontWeight.SemiBold,
                                color = visual.onSoft,
                            )
                            Icon(
                                imageVector = Icons.Filled.DateRange,
                                contentDescription = "修改效期",
                                tint = visual.onSoft,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    // 清砚组件语言：药卡顶部 3dp 状态色条（两端内收、底部微圆），远看即可分辨效期风险
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
            .background(visual.solid),
    )
    }
}

private data class FilterOption(
    val status: ExpiryStatus?,
    val label: String,
    val count: Int,
)
