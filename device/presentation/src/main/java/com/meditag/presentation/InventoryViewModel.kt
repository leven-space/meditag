package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.Board
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Pack
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.DeletePack
import com.meditag.domain.usecase.InventoryGroupItem
import com.meditag.domain.usecase.InventoryPackItem
import com.meditag.domain.usecase.InventorySummary
import com.meditag.domain.usecase.QueryMedicineInventory
import com.meditag.domain.usecase.UpdateMedicine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 库存详情照片的 UI 模型：[relativePath] 用于删除/设封面，[absolutePath] 用于解码显示。 */
data class InventoryPhoto(
    val relativePath: String,
    val absolutePath: String,
)

/**
 * 药箱库存页状态机（UDF + 不可变 State）：
 * - 实时读取本地档案，按药组聚合展示「×N 盒 + 最紧急效期」，支持状态筛选 + 搜索；
 * - 药组详情列出每个批次（盒）及「已贴 X/Y 板」：展示入库照片、编辑药组/批次字段、删批次清绑定；
 * - 写标签前可填板数生成槽位；支持单板补写/重写 NFC 标签。
 */
@HiltViewModel
class InventoryViewModel @Inject constructor(
    private val queryInventory: QueryMedicineInventory,
    private val medicineRepository: MedicineRepository,
    private val updateMedicine: UpdateMedicine,
    private val deletePack: DeletePack,
    private val bindTag: BindTag,
) : ViewModel() {

    data class EditDraft(
        val name: String = "",
        val spec: String = "",
        val producer: String = "",
        val productionDate: String = "",
        val expiryDate: String = "",
        val traceCode: String = "",
    )

    data class UiState(
        val loading: Boolean = false,
        val allItems: List<InventoryGroupItem> = emptyList(),
        val visibleItems: List<InventoryGroupItem> = emptyList(),
        val summary: InventorySummary = InventorySummary(),
        /** null 表示「全部」。 */
        val filter: ExpiryStatus? = null,
        val query: String = "",
        val error: String? = null,
        /** 列表操作结果提示（如删除成功）。 */
        val listMessage: String? = null,
        /** 当前打开的药组详情；null 表示未打开。 */
        val selected: InventoryGroupItem? = null,
        /** 详情双栏中当前选中的批次（盒）id；null 时取第一盒。 */
        val selectedPackId: String? = null,
        /** 保存编辑后提示重写 NFC 的批次 id（该盒存在已绑定药板时非空）。 */
        val rewritePromptPackId: String? = null,
        /** 正在逐板重写标签的批次 id；非空表示重写队列进行中，写成功一块自动推进下一块。 */
        val rewriteQueuePackId: String? = null,
        /** 各批次照片（相对路径 + 已解析的本机绝对路径），按 pack.id 分组。 */
        val photosByPackId: Map<String, List<InventoryPhoto>> = emptyMap(),
        val photosLoading: Boolean = false,
        /** 全屏查看中的照片所属盒 id 与档案相对路径；null 表示未打开照片查看器。 */
        val photoViewerPackId: String? = null,
        val photoViewerPath: String? = null,
        /** 照片删除/设封面进行中：禁用查看器操作按钮。 */
        val photoBusy: Boolean = false,
        /** 正在编辑的批次（盒）id；null 表示未编辑。 */
        val editingPackId: String? = null,
        val draft: EditDraft = EditDraft(),
        val detailError: String? = null,
        val detailMessage: String? = null,
        /** 等待二次确认删除的批次（盒）id。 */
        val confirmDeletePackId: String? = null,
        /** 等待用户填写药板数量的批次 id（该盒尚无药板槽位）。 */
        val askingBoardCountPackId: String? = null,
        val boardCountInput: Int = 1,
        /** 详情里当前等待写入标签的批次与药板。 */
        val writingPackId: String? = null,
        val writingBoardId: String? = null,
        val awaitingTagWrite: Boolean = false,
        val tagWriteMessage: String? = null,
        val tagWriteError: String? = null,
        val busy: Boolean = false,
    ) {
        val editing: Boolean get() = editingPackId != null
        val editingPack: Pack? get() = editingPackId?.let { id -> selected?.packs?.firstOrNull { it.pack.id == id }?.pack }
        val writingPack: Pack? get() = writingPackId?.let { id -> selected?.packs?.firstOrNull { it.pack.id == id }?.pack }
        val writingBoard: Board? get() = writingPack?.board(writingBoardId.orEmpty())

        /** 右栏当前展示的批次项：优先 selectedPackId，否则默认第一盒。 */
        val selectedPackItem: InventoryPackItem?
            get() = selectedPackId?.let { id -> selected?.packs?.firstOrNull { it.pack.id == id } }
                ?: selected?.packs?.firstOrNull()
    }

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var photoJob: Job? = null

    /**
     * 识别页「立即重写这张标签」带来的直达请求；冷启动时库存可能尚未加载完，
     * 先暂存目标，每次 [refresh] 成功后尝试落地（打开详情→选中药板→武装写标签）。
     */
    private var pendingExternalWrite: ExternalWriteTarget? = null

    private data class ExternalWriteTarget(val drugId: String, val packId: String, val boardId: String)

    init {
        refresh()
    }

    /**
     * 外部（碰一碰识别页）要求直接重写某块药板标签：打开对应药组详情并进入等待写标签状态。
     * 库存还没加载时暂存，[refresh] 完成后自动重试；目标不存在则静默丢弃（可能已被删除）。
     */
    fun startExternalBoardWrite(drugId: String, packId: String, boardId: String) {
        val target = ExternalWriteTarget(drugId, packId, boardId)
        pendingExternalWrite = target
        applyPendingExternalWrite()
    }

    /** 尝试把暂存的外部重写请求落到当前列表；命中并武装成功返回 true。 */
    private fun applyPendingExternalWrite(): Boolean {
        val target = pendingExternalWrite ?: return false
        val group = _uiState.value.allItems.firstOrNull { it.drug.id == target.drugId } ?: return false
        val pack = group.packs.firstOrNull { it.pack.id == target.packId }?.pack ?: return false
        if (pack.boards.none { it.id == target.boardId }) return false
        pendingExternalWrite = null
        openDetail(target.drugId)
        selectPack(target.packId)
        startBoardTagWrite(target.packId, target.boardId)
        return true
    }

    /** 重新读取本地档案；已有数据时保持旧列表可见，避免刷新闪烁；详情按药组 id 同步更新。 */
    fun refresh() {
        loadJob?.cancel()
        _uiState.value = _uiState.value.copy(loading = true, error = null)
        loadJob = viewModelScope.launch {
            try {
                val inventory = queryInventory()
                val current = _uiState.value
                val selectedId = current.selected?.drug?.id
                val refreshedSelected = selectedId?.let { id -> inventory.items.firstOrNull { it.drug.id == id } }
                _uiState.value = current.copy(
                    loading = false,
                    allItems = inventory.items,
                    visibleItems = filterItems(inventory.items, current.filter, current.query),
                    summary = inventory.summary,
                    error = null,
                    selected = refreshedSelected,
                )
                if (refreshedSelected != null) {
                    loadPhotos(refreshedSelected)
                } else if (selectedId != null) {
                    closeDetail()
                }
                // 冷启动直达重写：列表加载完成后补落地（内部会打开详情并武装写标签）
                applyPendingExternalWrite()
            } catch (e: CancellationException) {
                throw e
            } catch (e: MedicineRepositoryException) {
                _uiState.value = _uiState.value.copy(loading = false, error = e.message ?: "药箱读取失败，请重试")
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(loading = false, error = "药箱读取失败，请重试")
            }
        }
    }

    fun setFilter(status: ExpiryStatus?) {
        val current = _uiState.value
        _uiState.value = current.copy(
            filter = status,
            visibleItems = filterItems(current.allItems, status, current.query),
        )
    }

    fun setQuery(query: String) {
        val current = _uiState.value
        _uiState.value = current.copy(
            query = query,
            visibleItems = filterItems(current.allItems, current.filter, query),
        )
    }

    /** 打开药组详情并异步加载该药所有批次（盒）的入库照片。 */
    fun openDetail(drugId: String) {
        val item = _uiState.value.allItems.firstOrNull { it.drug.id == drugId } ?: return
        _uiState.value = _uiState.value.copy(
            selected = item,
            selectedPackId = item.packs.firstOrNull()?.pack?.id,
            rewritePromptPackId = null,
            rewriteQueuePackId = null,
            editingPackId = null,
            draft = EditDraft(),
            detailError = null,
            detailMessage = null,
            confirmDeletePackId = null,
            askingBoardCountPackId = null,
            boardCountInput = 1,
            writingPackId = null,
            writingBoardId = null,
            awaitingTagWrite = false,
            tagWriteMessage = null,
            tagWriteError = null,
            busy = false,
            listMessage = null,
            photosByPackId = emptyMap(),
            photosLoading = false,
        )
        loadPhotos(item)
    }

    /** 左栏选择某一盒：切换右栏详情；若正在编辑其它盒则先退出编辑（未保存修改不保留）。 */
    fun selectPack(packId: String) {
        val state = _uiState.value
        if (state.selected?.packs?.none { it.pack.id == packId } == true) return
        _uiState.value = state.copy(
            selectedPackId = packId,
            editingPackId = null,
            draft = EditDraft(),
            detailError = null,
            confirmDeletePackId = null,
            askingBoardCountPackId = null,
        )
    }

    /**
     * 药箱卡片上的效期胶囊快捷入口：打开药组详情并直接进入最紧急一盒的编辑，
     * 让老人/照护者从「看到临期」到「修改效期」只需一次点击。
     */
    fun quickEdit(drugId: String) {
        val group = _uiState.value.allItems.firstOrNull { it.drug.id == drugId } ?: return
        val mostUrgentPackId = group.packs
            .sortedWith(compareBy(nullsLast()) { it.pack.expiryDate })
            .firstOrNull()?.pack?.id
        openDetail(drugId)
        if (mostUrgentPackId != null) startEdit(mostUrgentPackId)
    }

    /** 关闭详情并清理编辑/删除/写标签的临时状态。 */
    fun closeDetail() {
        photoJob?.cancel()
        _uiState.value = _uiState.value.copy(
            selected = null,
            selectedPackId = null,
            rewritePromptPackId = null,
            rewriteQueuePackId = null,
            photosByPackId = emptyMap(),
            photosLoading = false,
            photoViewerPackId = null,
            photoViewerPath = null,
            photoBusy = false,
            editingPackId = null,
            draft = EditDraft(),
            detailError = null,
            detailMessage = null,
            confirmDeletePackId = null,
            askingBoardCountPackId = null,
            boardCountInput = 1,
            writingPackId = null,
            writingBoardId = null,
            awaitingTagWrite = false,
            tagWriteMessage = null,
            tagWriteError = null,
            busy = false,
        )
    }

    fun startEdit(packId: String) {
        val state = _uiState.value
        val group = state.selected ?: return
        val pack = group.packs.firstOrNull { it.pack.id == packId }?.pack ?: return
        val drug = group.drug
        _uiState.value = state.copy(
            editingPackId = packId,
            selectedPackId = packId,
            draft = EditDraft(
                name = drug.name,
                spec = drug.spec.orEmpty(),
                producer = drug.producer.orEmpty(),
                productionDate = pack.productionDate.orEmpty(),
                expiryDate = pack.expiryDate.orEmpty(),
                traceCode = pack.traceCode.orEmpty(),
            ),
            detailError = null,
            detailMessage = null,
            confirmDeletePackId = null,
            askingBoardCountPackId = null,
            tagWriteMessage = null,
            tagWriteError = null,
        )
    }

    fun updateDraft(draft: EditDraft) {
        _uiState.value = _uiState.value.copy(draft = draft, detailError = null)
    }

    fun cancelEdit() {
        _uiState.value = _uiState.value.copy(editingPackId = null, draft = EditDraft(), detailError = null)
    }

    /** 保存编辑：更新药组字段（药名/规格/厂家）与该盒字段，统一校验后落库并刷新列表与详情。 */
    fun saveEdit() {
        val current = _uiState.value
        val group = current.selected ?: return
        val editingPackId = current.editingPackId ?: return
        val existingPack = group.packs.firstOrNull { it.pack.id == editingPackId }?.pack ?: return
        if (current.busy) return
        val draft = current.draft
        val drug = group.drug.copy(
            name = draft.name.trim(),
            spec = draft.spec.trim().ifEmpty { null },
            producer = draft.producer.trim().ifEmpty { null },
        )
        val pack = existingPack.copy(
            productionDate = draft.productionDate.trim().ifEmpty { null },
            expiryDate = draft.expiryDate.trim().ifEmpty { null },
            traceCode = draft.traceCode.trim().ifEmpty { null },
        )
        // NFC 自包含载荷含药名/规格/厂家/生产期/效期/追溯码；这些字段变更且已贴过标签时提示重写
        val payloadChanged = drug.name != group.drug.name ||
            drug.spec.orEmpty() != group.drug.spec.orEmpty() ||
            drug.producer.orEmpty() != group.drug.producer.orEmpty() ||
            pack.productionDate.orEmpty() != existingPack.productionDate.orEmpty() ||
            pack.expiryDate.orEmpty() != existingPack.expiryDate.orEmpty() ||
            pack.traceCode.orEmpty() != existingPack.traceCode.orEmpty()
        val hasBoundBoards = existingPack.boards.any { !it.nfcUid.isNullOrBlank() }
        val needsTagRewrite = payloadChanged && hasBoundBoards
        _uiState.value = current.copy(busy = true, detailError = null)
        viewModelScope.launch {
            try {
                updateMedicine(drug, pack)
                val inventory = queryInventory()
                val latest = _uiState.value
                val refreshed = inventory.items.firstOrNull { it.drug.id == drug.id }
                _uiState.value = latest.copy(
                    busy = false,
                    editingPackId = null,
                    draft = EditDraft(),
                    allItems = inventory.items,
                    visibleItems = filterItems(inventory.items, latest.filter, latest.query),
                    summary = inventory.summary,
                    selected = refreshed ?: latest.selected,
                    selectedPackId = editingPackId,
                    rewritePromptPackId = if (needsTagRewrite) editingPackId else latest.rewritePromptPackId,
                    detailMessage = if (needsTagRewrite) "已保存修改，标签内容需要更新" else "已保存修改",
                )
                refreshed?.let(::loadPhotos)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    busy = false,
                    detailError = e.message ?: "保存失败，请重试",
                )
            }
        }
    }

    fun requestDelete(packId: String) {
        if (_uiState.value.selected == null) return
        _uiState.value = _uiState.value.copy(
            confirmDeletePackId = packId,
            detailError = null,
            detailMessage = null,
        )
    }

    fun cancelDelete() {
        _uiState.value = _uiState.value.copy(confirmDeletePackId = null, detailError = null)
    }

    /** 删除当前确认的一盒：清照片与药板绑定；药组无剩余盒时详情关闭并回到列表。 */
    fun confirmDelete() {
        val current = _uiState.value
        val packId = current.confirmDeletePackId ?: return
        if (current.busy) return
        val drugName = current.selected?.drug?.name ?: "药盒"
        _uiState.value = current.copy(busy = true, detailError = null)
        viewModelScope.launch {
            try {
                deletePack(packId)
                val inventory = queryInventory()
                val latest = _uiState.value
                val selectedId = latest.selected?.drug?.id
                val refreshed = selectedId?.let { id -> inventory.items.firstOrNull { it.drug.id == id } }
                if (refreshed == null) {
                    _uiState.value = latest.copy(
                        busy = false,
                        selected = null,
                        photosByPackId = emptyMap(),
                        photosLoading = false,
                        confirmDeletePackId = null,
                        editingPackId = null,
                        awaitingTagWrite = false,
                        writingPackId = null,
                        writingBoardId = null,
                        allItems = inventory.items,
                        visibleItems = filterItems(inventory.items, latest.filter, latest.query),
                        summary = inventory.summary,
                        listMessage = "已删除「$drugName」的一盒",
                    )
                } else {
                    _uiState.value = latest.copy(
                        busy = false,
                        confirmDeletePackId = null,
                        allItems = inventory.items,
                        visibleItems = filterItems(inventory.items, latest.filter, latest.query),
                        summary = inventory.summary,
                        selected = refreshed,
                        detailMessage = "已删除「$drugName」的一盒",
                    )
                    loadPhotos(refreshed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    busy = false,
                    detailError = e.message ?: "删除失败，请重试",
                )
            }
        }
    }

    /** 某盒尚无药板时点「写标签」：先弹出药板数量（默认 1 板）生成槽位。 */
    fun requestPackTagWrite(packId: String) {
        val state = _uiState.value
        if (state.awaitingTagWrite || state.busy) return
        val pack = state.selected?.packs?.firstOrNull { it.pack.id == packId }?.pack ?: return
        if (pack.boards.isNotEmpty()) {
            val next = pack.boards.firstOrNull { it.nfcUid.isNullOrBlank() } ?: return
            startBoardTagWrite(packId, next.id)
            return
        }
        _uiState.value = state.copy(
            askingBoardCountPackId = packId,
            boardCountInput = 1,
            detailError = null,
            detailMessage = null,
            tagWriteMessage = null,
            tagWriteError = null,
        )
    }

    fun adjustBoardCountInput(delta: Int) {
        val state = _uiState.value
        _uiState.value = state.copy(
            boardCountInput = (state.boardCountInput + delta).coerceIn(1, Pack.MAX_BOARDS),
        )
    }

    fun cancelBoardCountPrompt() {
        _uiState.value = _uiState.value.copy(askingBoardCountPackId = null, boardCountInput = 1)
    }

    /** 确认板数：生成药板槽位并进入第 1 板等待写标签状态。 */
    fun confirmBoardCountAndWrite() {
        val state = _uiState.value
        val packId = state.askingBoardCountPackId ?: return
        if (state.busy) return
        val count = state.boardCountInput.coerceIn(1, Pack.MAX_BOARDS)
        _uiState.value = state.copy(busy = true, detailError = null, askingBoardCountPackId = null)
        viewModelScope.launch {
            try {
                val updated = medicineRepository.setBoardCount(packId, count)
                val inventory = queryInventory()
                val latest = _uiState.value
                val selectedId = latest.selected?.drug?.id
                val refreshed = selectedId?.let { id -> inventory.items.firstOrNull { it.drug.id == id } }
                val next = updated.boards.firstOrNull { it.nfcUid.isNullOrBlank() }
                _uiState.value = latest.copy(
                    busy = false,
                    allItems = inventory.items,
                    visibleItems = filterItems(inventory.items, latest.filter, latest.query),
                    summary = inventory.summary,
                    selected = refreshed ?: latest.selected,
                    writingPackId = packId,
                    writingBoardId = next?.id,
                    awaitingTagWrite = next != null,
                    tagWriteMessage = null,
                    tagWriteError = null,
                )
                refreshed?.let(::loadPhotos)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    busy = false,
                    detailError = e.message ?: "准备药板失败，请重试",
                )
            }
        }
    }

    /** 对指定药板进入等待写标签（补写未贴板 / 重写已贴板）。 */
    fun startBoardTagWrite(packId: String, boardId: String) {
        val state = _uiState.value
        if (state.awaitingTagWrite || state.busy) return
        _uiState.value = state.copy(
            writingPackId = packId,
            writingBoardId = boardId,
            awaitingTagWrite = true,
            tagWriteMessage = null,
            tagWriteError = null,
            detailError = null,
            detailMessage = null,
        )
    }

    /** 生成当前药板的自包含 NFC 载荷（含板号）；药名缺失/过长时返回 null。 */
    fun buildTagPayload(): NfcMedicinePayload? {
        val state = _uiState.value
        val group = state.selected ?: return null
        val pack = group.packs.firstOrNull { it.pack.id == state.writingPackId }?.pack ?: return null
        val board = state.writingBoardId?.let { pack.board(it) }
        val payload = NfcMedicinePayload.fromPack(group.drug, pack, board)
        return payload.takeIf { runCatching { it.encodeCandidates() }.isSuccess }
    }

    /** 取消等待写标签（离开详情/页面或用户取消重写队列时调用）；保留重写提示，方便稍后继续。 */
    fun cancelTagWrite() {
        _uiState.value = _uiState.value.copy(
            awaitingTagWrite = false,
            writingPackId = null,
            writingBoardId = null,
            rewriteQueuePackId = null,
        )
    }

    /**
     * 效期等字段修改后，对该盒所有已绑定药板启动逐板重写队列：
     * 先写第一块，[onTagWritten] 成功后自动推进下一块，直到全部更新；每块仍需用户把标签贴近手机。
     */
    fun startRewriteQueue(packId: String) {
        val state = _uiState.value
        val pack = state.selected?.packs?.firstOrNull { it.pack.id == packId }?.pack ?: return
        val firstBound = pack.boards.filter { !it.nfcUid.isNullOrBlank() }.minByOrNull { it.index } ?: return
        _uiState.value = state.copy(rewriteQueuePackId = packId, rewritePromptPackId = packId)
        startBoardTagWrite(packId, firstBound.id)
    }

    /** NFC 写入结果回调：写成功才绑定 UID 到指定药板，并刷新详情板数状态。 */
    fun onTagWritten(tagUid: String, written: Boolean, failureReason: String? = null) {
        if (!written) {
            _uiState.value = _uiState.value.copy(
                awaitingTagWrite = false,
                writingPackId = null,
                writingBoardId = null,
                rewriteQueuePackId = null,
                tagWriteError = failureReason ?: "标签写入失败，请换个标签或重试",
            )
            return
        }
        val state = _uiState.value
        val packId = state.writingPackId
        val boardId = state.writingBoardId
        if (packId.isNullOrBlank() || boardId.isNullOrBlank()) {
            _uiState.value = state.copy(
                awaitingTagWrite = false,
                writingPackId = null,
                writingBoardId = null,
                tagWriteError = "缺少药板信息，请重新操作",
            )
            return
        }
        _uiState.value = state.copy(
            awaitingTagWrite = false,
            busy = true,
            tagWriteMessage = null,
            tagWriteError = null,
        )
        viewModelScope.launch {
            try {
                val updated = bindTag(tagUid, packId, boardId)
                val inventory = queryInventory()
                val latest = _uiState.value
                val selectedId = latest.selected?.drug?.id
                val refreshed = selectedId?.let { id -> inventory.items.firstOrNull { it.drug.id == id } }
                val writtenBoard = updated.board(boardId)
                _uiState.value = latest.copy(
                    busy = false,
                    allItems = inventory.items,
                    visibleItems = filterItems(inventory.items, latest.filter, latest.query),
                    summary = inventory.summary,
                    selected = refreshed ?: latest.selected,
                    writingPackId = null,
                    writingBoardId = null,
                    awaitingTagWrite = false,
                    tagWriteMessage = "第 ${writtenBoard?.index ?: "?"} 板标签写入成功，已贴 ${updated.boundBoardCount}/${updated.boards.size} 板",
                )
                refreshed?.let(::loadPhotos)
                // 重写队列：本板成功后自动进入下一已绑定板，全部完成后清提示
                if (latest.rewriteQueuePackId == packId) {
                    val writtenIndex = writtenBoard?.index ?: 0
                    val nextBoard = updated.boards
                        .filter { !it.nfcUid.isNullOrBlank() }
                        .sortedBy { it.index }
                        .firstOrNull { it.index > writtenIndex }
                    if (nextBoard != null) {
                        startBoardTagWrite(packId, nextBoard.id)
                    } else {
                        _uiState.value = _uiState.value.copy(
                            rewriteQueuePackId = null,
                            rewritePromptPackId = null,
                            tagWriteMessage = "这盒的标签已全部按新信息重写",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    busy = false,
                    writingPackId = null,
                    writingBoardId = null,
                    rewriteQueuePackId = null,
                    tagWriteError = "标签已写入，但本机档案保存失败，请重新绑定",
                )
            }
        }
    }

    private fun loadPhotos(group: InventoryGroupItem) {
        photoJob?.cancel()
        val hasPhotos = group.packs.any { it.pack.photos.isNotEmpty() }
        _uiState.value = _uiState.value.copy(photosByPackId = emptyMap(), photosLoading = hasPhotos)
        if (!hasPhotos) return
        photoJob = viewModelScope.launch {
            val map = group.packs.associate { item ->
                item.pack.id to item.pack.photos.mapNotNull { photo ->
                    val absolute = medicineRepository.resolvePhotoPath(photo.relativePath) ?: return@mapNotNull null
                    InventoryPhoto(relativePath = photo.relativePath, absolutePath = absolute)
                }
            }.filterValues { it.isNotEmpty() }
            if (_uiState.value.selected?.drug?.id == group.drug.id) {
                _uiState.value = _uiState.value.copy(photosByPackId = map, photosLoading = false)
            }
        }
    }

    /** 打开全屏照片查看器（删除/设封面的操作入口）。 */
    fun openPhotoViewer(packId: String, relativePath: String) {
        _uiState.value = _uiState.value.copy(
            photoViewerPackId = packId,
            photoViewerPath = relativePath,
            photoBusy = false,
            detailError = null,
        )
    }

    fun closePhotoViewer() {
        _uiState.value = _uiState.value.copy(
            photoViewerPackId = null,
            photoViewerPath = null,
            photoBusy = false,
        )
    }

    /** 删除查看器当前照片：仓储同时删文件与档案引用，成功后关闭查看器并刷新详情。 */
    fun deleteViewedPhoto() {
        val state = _uiState.value
        val packId = state.photoViewerPackId ?: return
        val relativePath = state.photoViewerPath ?: return
        if (state.photoBusy) return
        _uiState.value = state.copy(photoBusy = true, detailError = null, detailMessage = null)
        viewModelScope.launch {
            try {
                medicineRepository.deletePackPhoto(packId, relativePath)
                reloadAfterPhotoMutation(closeViewer = true, message = "照片已删除")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    photoBusy = false,
                    detailError = e.message ?: "删除照片失败，请重试",
                )
            }
        }
    }

    /** 把查看器当前照片设为封面（移到列表首位），查看器保持打开以便继续管理。 */
    fun setViewedPhotoCover() {
        val state = _uiState.value
        val packId = state.photoViewerPackId ?: return
        val relativePath = state.photoViewerPath ?: return
        if (state.photoBusy) return
        _uiState.value = state.copy(photoBusy = true, detailError = null, detailMessage = null)
        viewModelScope.launch {
            try {
                medicineRepository.setPackPhotoCover(packId, relativePath)
                reloadAfterPhotoMutation(closeViewer = false, message = "已设为封面")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    photoBusy = false,
                    detailError = e.message ?: "设置封面失败，请重试",
                )
            }
        }
    }

    /** 照片增删/排序后统一刷新列表与当前药组详情；[closeViewer] 时同步关闭查看器。 */
    private suspend fun reloadAfterPhotoMutation(closeViewer: Boolean, message: String) {
        val inventory = queryInventory()
        val latest = _uiState.value
        val selectedId = latest.selected?.drug?.id
        val refreshed = selectedId?.let { id -> inventory.items.firstOrNull { it.drug.id == id } }
        _uiState.value = latest.copy(
            photoBusy = false,
            photoViewerPackId = if (closeViewer) null else latest.photoViewerPackId,
            photoViewerPath = if (closeViewer) null else latest.photoViewerPath,
            allItems = inventory.items,
            visibleItems = filterItems(inventory.items, latest.filter, latest.query),
            summary = inventory.summary,
            selected = refreshed ?: latest.selected,
            detailMessage = message,
        )
        refreshed?.let(::loadPhotos)
    }

    private fun filterItems(
        items: List<InventoryGroupItem>,
        filter: ExpiryStatus?,
        query: String,
    ): List<InventoryGroupItem> {
        val keyword = query.trim()
        return items.filter { group ->
            val statusMatch = filter == null || group.status == filter
            val queryMatch = keyword.isEmpty() || matchesQuery(group, keyword)
            statusMatch && queryMatch
        }
    }

    private fun matchesQuery(group: InventoryGroupItem, keyword: String): Boolean {
        val drug = group.drug
        return drug.name.contains(keyword, ignoreCase = true) ||
            drug.spec?.contains(keyword, ignoreCase = true) == true ||
            drug.producer?.contains(keyword, ignoreCase = true) == true ||
            group.packs.any { it.pack.traceCode?.contains(keyword, ignoreCase = true) == true }
    }
}
