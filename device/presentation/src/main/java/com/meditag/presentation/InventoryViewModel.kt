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
        /** 各批次照片解析后的本机绝对路径，按 pack.id 分组。 */
        val photosByPackId: Map<String, List<String>> = emptyMap(),
        val photosLoading: Boolean = false,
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
    }

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var photoJob: Job? = null

    init {
        refresh()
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

    /** 关闭详情并清理编辑/删除/写标签的临时状态。 */
    fun closeDetail() {
        photoJob?.cancel()
        _uiState.value = _uiState.value.copy(
            selected = null,
            photosByPackId = emptyMap(),
            photosLoading = false,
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
                    detailMessage = "已保存修改",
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

    /** 取消等待写标签（离开详情/页面时调用）。 */
    fun cancelTagWrite() {
        _uiState.value = _uiState.value.copy(
            awaitingTagWrite = false,
            writingPackId = null,
            writingBoardId = null,
        )
    }

    /** NFC 写入结果回调：写成功才绑定 UID 到指定药板，并刷新详情板数状态。 */
    fun onTagWritten(tagUid: String, written: Boolean, failureReason: String? = null) {
        if (!written) {
            _uiState.value = _uiState.value.copy(
                awaitingTagWrite = false,
                writingPackId = null,
                writingBoardId = null,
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    busy = false,
                    writingPackId = null,
                    writingBoardId = null,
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
                    medicineRepository.resolvePhotoPath(photo.relativePath)
                }
            }.filterValues { it.isNotEmpty() }
            if (_uiState.value.selected?.drug?.id == group.drug.id) {
                _uiState.value = _uiState.value.copy(photosByPackId = map, photosLoading = false)
            }
        }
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
