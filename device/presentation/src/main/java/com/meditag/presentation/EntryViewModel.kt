package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.IdentitySource
import com.meditag.domain.model.MedicineBatch
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.TagUid
import com.meditag.domain.repository.FailureKind
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.PackTagWriteStep
import com.meditag.domain.usecase.RegisterMedicineBatch
import com.meditag.domain.usecase.TagWriteFailure
import com.meditag.domain.usecase.WritePackTags
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 多板录入状态机（UDF，契约 §3.1 / 原型 v2 §3.6.2）：
 * 填一次药名与效期 → 选板数 N → 逐板「贴+碰」写 N 个 UID（各自回读）→ 一次事务上报。
 * AI/扫码候选只预填并显示可信度，必须人工确认才落库；失败大字提示重试，不做本地待报队列。
 */
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val registerBatch: RegisterMedicineBatch,
    private val writePackTags: WritePackTags,
) : ViewModel() {

    enum class Step { DETAILS, PACK_TAGS, SAVING, DONE }

    data class UiState(
        val step: Step = Step.DETAILS,
        val name: String = "",
        val productionDate: String = "",
        val expiryDate: String = "",
        val batchNo: String = "",
        /** 药名是否由 AI 候选预填（仍须人工确认）。 */
        val nameFromAi: Boolean = false,
        val aiNotice: String? = null,
        val packCount: Int = 1,
        /** 逐板标签 UID，下标 = 板序号 - 1；null 表示该板还没写到标签。 */
        val writtenUids: List<String?> = listOf(null),
        val writeSteps: List<PackTagWriteStep> = emptyList(),
        /** 下一块待贴的板序号；null = 全部贴完。 */
        val awaitingPackIndex: Int? = null,
        val hint: String? = null,
        val saving: Boolean = false,
        val saved: MedicineBatch? = null,
        val error: String? = null,
    ) {
        fun uidOf(packIndex: Int): String? = writtenUids.getOrNull(packIndex - 1)

        fun writtenCount(): Int = writtenUids.count { it != null }

        val maxPacks: Int get() = WritePackTags.MAX_PACKS
    }

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var cursor: Int = NOT_STARTED
    private var identitySource: IdentitySource = IdentitySource.MANUAL

    fun onNameChange(value: String) = update { copy(name = value, nameFromAi = false, error = null) }
    fun onProductionDateChange(value: String) = update { copy(productionDate = value, error = null) }
    fun onExpiryDateChange(value: String) = update { copy(expiryDate = value, error = null) }
    fun onBatchNoChange(value: String) = update { copy(batchNo = value, error = null) }

    /** AI/扫码候选只做预填 + 展示可信度，仍需人工确认；AI 不作药品身份数据源。 */
    fun applyCandidate(candidate: MedicineCandidate) = update {
        copy(
            name = candidate.name ?: name,
            nameFromAi = !candidate.name.isNullOrBlank(),
            productionDate = candidate.productionDate ?: productionDate,
            expiryDate = candidate.expiryDate ?: expiryDate,
            aiNotice = candidateNotice(candidate),
            error = null,
        )
    }

    /**
     * 碰一碰分流到建档：这张标签还没建档，第一板就用它，省掉重复贴一次。
     */
    fun beginWithKnownTag(rawUid: String) {
        val uid = TagUid.normalize(rawUid)
        if (uid == null) {
            update { copy(error = "没读到标签编号，请重新贴一下") }
            return
        }
        identitySource = IdentitySource.NFC
        cursor = NOT_STARTED
        _uiState.value = UiState(
            packCount = 1,
            writtenUids = listOf(uid),
            writeSteps = writePackTags.plan(1),
            awaitingPackIndex = null,
            hint = "这张标签已经读到了，填好药名和有效期就能入库",
        )
    }

    /** 选板数 N：进入逐板贴标签步骤（§3.6.2 多板建档）。 */
    fun startTagging(packCount: Int) {
        if (packCount !in 1..WritePackTags.MAX_PACKS) {
            update { copy(error = "板数只能选 1 到 ${WritePackTags.MAX_PACKS} 板") }
            return
        }
        cursor = 1
        _uiState.value = _uiState.value.copy(
            step = Step.PACK_TAGS,
            packCount = packCount,
            writtenUids = List(packCount) { null },
            writeSteps = writePackTags.plan(packCount),
            awaitingPackIndex = 1,
            hint = writePackTags.plan(packCount).first().hint,
            error = null,
        )
    }

    /**
     * 单板写标签结果（回读校验由 data 层 NFC 完成）。
     * @param ok 仅当写入并回读一致时为 true。
     */
    fun onTagWritten(packIndex: Int, uid: String, ok: Boolean, message: String? = null) {
        val s = _uiState.value
        if (s.step != Step.PACK_TAGS || packIndex != cursor) return
        if (!ok) {
            update { copy(error = message ?: "标签写入没成功，请再贴一次") }
            return
        }
        val normalized = TagUid.normalize(uid)
        if (normalized == null) {
            update { copy(error = "没读到标签编号，请重新贴一下") }
            return
        }
        val duplicatedAt = s.writtenUids.indexOfFirst { it == normalized }
        if (duplicatedAt >= 0 && duplicatedAt != packIndex - 1) {
            update { copy(error = "这张标签已经贴给第 ${duplicatedAt + 1} 板了，请换一张") }
            return
        }
        cursor += 1
        updateWritten(packIndex, normalized)
    }

    /** 这块先不贴（网页会提示「待补标签」）。 */
    fun skipCurrentPack() {
        val s = _uiState.value
        if (s.step != Step.PACK_TAGS || cursor > s.packCount) return
        cursor += 1
        update { copy(error = null, awaitingPackIndex = nextAwaiting(), hint = nextHint()) }
    }

    /** 返回上一步改药名/效期。 */
    fun backToDetails() {
        cursor = NOT_STARTED
        update { copy(step = Step.DETAILS, awaitingPackIndex = null, hint = null, error = null) }
    }

    /** 人工确认入库：一次事务上报 1 批次 + N 板 + N 标签（失败整体回滚，由云端保证）。 */
    fun confirmAndSave() {
        val s = _uiState.value
        if (s.saving) return
        if (s.name.isBlank()) {
            update { copy(error = "药品名称不能为空，请重新录入") }
            return
        }
        // 贴标签步骤先做重复/非法校验；「还没贴」允许入库，云端会让网页提示「待补标签」
        if (s.step == Step.PACK_TAGS) {
            val blocking = writePackTags.audit(s.writtenUids).firstFailure()?.takeIf {
                it.failure == TagWriteFailure.DUPLICATE || it.failure == TagWriteFailure.MALFORMED
            }
            if (blocking != null) {
                update {
                    copy(
                        error = if (blocking.failure == TagWriteFailure.DUPLICATE) {
                            "第 ${blocking.packIndex} 板贴了重复标签，请换一张"
                        } else {
                            "第 ${blocking.packIndex} 板标签编号异常，请重写"
                        },
                    )
                }
                return
            }
        }
        val tagUids = s.writtenUids

        _uiState.value = s.copy(step = Step.SAVING, saving = true, error = null)
        viewModelScope.launch {
            _uiState.value = try {
                val saved = registerBatch(
                    candidate = MedicineCandidate(),
                    confirmedName = s.name,
                    confirmedBatchNo = s.batchNo,
                    confirmedProductionDate = s.productionDate,
                    confirmedExpiryDate = s.expiryDate,
                    identitySource = identitySource,
                    tagUids = tagUids,
                )
                _uiState.value.copy(step = Step.DONE, saving = false, saved = saved)
            } catch (e: MedicineRepositoryException) {
                _uiState.value.copy(step = s.step, saving = false, error = saveFailureMessage(e))
            } catch (e: IllegalArgumentException) {
                _uiState.value.copy(step = s.step, saving = false, error = e.message ?: "药品信息不完整，请检查")
            } catch (_: Exception) {
                _uiState.value.copy(step = s.step, saving = false, error = "网络异常，请重试")
            }
        }
    }

    /** 继续录入下一盒（保留当前页面，清空字段）。 */
    fun reset() {
        cursor = NOT_STARTED
        identitySource = IdentitySource.MANUAL
        _uiState.value = UiState()
    }

    private fun updateWritten(packIndex: Int, uid: String) {
        val s = _uiState.value
        val uids = s.writtenUids.toMutableList()
        uids[packIndex - 1] = uid
        _uiState.value = s.copy(
            writtenUids = uids,
            awaitingPackIndex = nextAwaiting(),
            hint = nextHint(),
            error = null,
        )
    }

    private fun nextAwaiting(): Int? {
        val s = _uiState.value
        return cursor.takeIf { it in 1..s.packCount }
    }

    private fun nextHint(): String {
        val s = _uiState.value
        val next = nextAwaiting() ?: return "全部贴好了，点「确认入库」"
        return s.writeSteps.getOrNull(next - 1)?.hint ?: "把第 $next 板的标签贴近手机背面"
    }

    private fun saveFailureMessage(e: MedicineRepositoryException): String = when (e.kind) {
        FailureKind.DUPLICATE_BATCH -> "这个批号已经建档了。是给同一盒加板吗？可以先不填批号再试"
        FailureKind.UID_ALREADY_BOUND -> "有标签已经贴在别的药上了，请换一张空白标签"
        FailureKind.NETWORK -> "网络异常，请重试"
        else -> e.message ?: "保存失败，请重试"
    }

    private fun candidateNotice(candidate: MedicineCandidate): String? {
        val name = candidate.name ?: return null
        return "AI 建议药名「$name」，可信度 ${candidate.nameConfidencePercent()}%，请核对后再入库"
    }

    private fun update(block: UiState.() -> UiState) {
        _uiState.value = _uiState.value.block()
    }

    private companion object {
        const val NOT_STARTED = 0
    }
}
