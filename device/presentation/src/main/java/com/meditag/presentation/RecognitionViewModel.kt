package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.LookupDrugInstruction
import com.meditag.domain.usecase.ReadTaggedMedicine
import com.meditag.domain.usecase.TagContentException
import com.meditag.domain.usecase.TagTapIssue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 识别读取端状态机（UDF + 不可变 State）。碰一碰零点击触发 [loadByTagContent]：
 * 新版自包含载荷优先展示（药名/规格/厂家/效期/追溯码/板号），再按标签 UID 定位本地 板→Pack→Drug，
 * 展示同药其他盒/板数，本地档案与标签不一致时提示重写；同时后台预取说明书要点。
 *
 * 本页不再自动语音播报、不再内嵌问答：语音问答统一由全局
 * [com.meditag.presentation.assistant.AssistantViewModel] 承接，老人有疑问可点全局麦克风直接问。
 */
@HiltViewModel
class RecognitionViewModel @Inject constructor(
    private val readTaggedMedicine: ReadTaggedMedicine,
    private val lookupDrugInstruction: LookupDrugInstruction,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = false,
        val medicineName: String? = null,
        val spec: String? = null,
        val producer: String? = null,
        val productionDate: String? = null,
        val expiryDate: String? = null,
        val traceCode: String? = null,
        /** 药板号，如 `1/3`。 */
        val boardLabel: String? = null,
        val status: ExpiryStatus = ExpiryStatus.UNKNOWN,
        val error: String? = null,
        /** 碰一碰标签分类问题（空白/外来标签）；非空时识别页展示「去录入并写标签」分流卡片。 */
        val issue: TagTapIssue? = null,
        /** 本次碰一碰的标签硬件 UID（分流后写标/重写链路备用）。 */
        val tagUid: String? = null,
        /** UID 命中的本地药组/批次/药板 id：不一致时一键重写直达该药板。 */
        val matchedDrugId: String? = null,
        val matchedPackId: String? = null,
        val matchedBoardId: String? = null,
        /** 本地档案定位提示（同药其他盒/板数，或本机未找到档案）。 */
        val archiveNotice: String? = null,
        /** 本地档案与标签内容不一致，建议重写标签。 */
        val mismatchWarning: String? = null,
        /** 说明书要点（后台预取；失败不影响主信息展示）。 */
        val instruction: DrugInstruction? = null,
        val instructionLoading: Boolean = false,
        val instructionError: String? = null,
        val showInstruction: Boolean = false,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** 当前标签对应的药品上下文（说明书上下文来源）。 */
    private var lastContext: TagContext? = null

    /** 标签原文（新版自包含载荷）+ 标签硬件 UID → 载荷展示 + 本地档案定位 + 预取说明书。 */
    fun loadByTagContent(rawTagContent: String, tagUid: String? = null) {
        lastContext = null
        val raw = rawTagContent.trim()
        if (raw.isEmpty()) {
            _uiState.value = UiState(
                issue = TagTapIssue.EMPTY,
                tagUid = tagUid,
                error = ReadTaggedMedicine.EMPTY_TAG_MESSAGE,
            )
            return
        }
        _uiState.value = UiState(loading = true, tagUid = tagUid)
        viewModelScope.launch {
            _uiState.value = try {
                val result = readTaggedMedicine(raw, tagUid)
                lastContext = TagContext(
                    name = result.drugName,
                    productionDate = result.productionDate,
                    expiryDate = result.expiryDate,
                    traceCode = result.traceCode,
                )
                UiState(
                    medicineName = result.drugName,
                    spec = result.spec,
                    producer = result.producer,
                    productionDate = result.productionDate,
                    expiryDate = result.expiryDate,
                    traceCode = result.traceCode,
                    boardLabel = result.boardLabel,
                    status = result.status,
                    tagUid = tagUid,
                    matchedDrugId = result.matchedDrugId,
                    matchedPackId = result.matchedPackId,
                    matchedBoardId = result.matchedBoardId,
                    archiveNotice = buildArchiveNotice(result),
                    mismatchWarning = if (result.archiveMismatch) {
                        "本机档案和这张标签内容不一致，建议重新写入标签"
                    } else {
                        null
                    },
                )
            } catch (e: TagContentException) {
                // 空白/外来标签：保留分类与 UID，识别页据此给「录入并写标签」直达动作
                UiState(
                    issue = e.issue,
                    tagUid = tagUid,
                    error = e.message ?: "读取失败，请重试",
                )
            } catch (e: MedicineRepositoryException) {
                UiState(tagUid = tagUid, error = e.message ?: "读取失败，请重试")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UiState(tagUid = tagUid, error = "读取失败，请重试")
            }
            val state = _uiState.value
            if (state.medicineName != null) {
                lastContext?.let(::loadInstruction)
            }
        }
    }

    fun retry(rawTagContent: String, tagUid: String? = null) = loadByTagContent(rawTagContent, tagUid)

    private fun buildArchiveNotice(result: ReadTaggedMedicine.RecognitionResult): String? = when {
        !result.matchedLocal -> "本机药箱里没有找到这盒药的记录，仅按标签内容显示"
        result.otherPackCount > 0 ->
            "这种药药箱里还有 ${result.otherPackCount} 盒，共 ${result.totalBoardCount} 板（已贴 ${result.boundBoardCount} 板）"

        result.totalBoardCount > 0 ->
            "这种药共 ${result.totalBoardCount} 板（已贴 ${result.boundBoardCount} 板）"

        else -> null
    }

    /** 打开说明书全屏面板；尚未查到/上次失败时自动重试一次。 */
    fun openInstruction() {
        val context = lastContext ?: return
        _uiState.value = _uiState.value.copy(showInstruction = true)
        if (_uiState.value.instruction == null && !_uiState.value.instructionLoading) {
            loadInstruction(context)
        }
    }

    fun closeInstruction() {
        _uiState.value = _uiState.value.copy(showInstruction = false)
    }

    /** 重新查询说明书要点（不重新读标签）。 */
    fun retryInstruction() {
        lastContext?.let(::loadInstruction)
    }

    /** 后台预取说明书：失败只记录错误文案，可点「看说明书」重试，不影响主信息。 */
    private fun loadInstruction(context: TagContext) {
        _uiState.value = _uiState.value.copy(instructionLoading = true, instructionError = null)
        viewModelScope.launch {
            try {
                val instruction = lookupDrugInstruction(context.name, context.traceCode)
                _uiState.value = _uiState.value.copy(
                    instructionLoading = false,
                    instruction = instruction,
                    instructionError = if (instruction == null) INSTRUCTION_MISSING else null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    instructionLoading = false,
                    instructionError = e.message ?: INSTRUCTION_FAILED,
                )
            }
        }
    }

    private data class TagContext(
        val name: String,
        val productionDate: String?,
        val expiryDate: String?,
        val traceCode: String?,
    )

    private companion object {
        const val INSTRUCTION_MISSING = "说明书没查到，可点重新查询"
        const val INSTRUCTION_FAILED = "说明书查询失败，请重试"
    }
}
