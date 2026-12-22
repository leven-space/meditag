package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.TaggedMedicine
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import java.time.LocalDate

/**
 * 碰一碰读取用例（单机模式，纯 JVM 可单测）：
 * 1. 标签内是自包含载荷 [NfcMedicinePayload] → 先按载荷展示（不依赖本地档案/后台，换机可读）；
 *    非本格式统一提示「不是 MediTag 标签」，不做 UID 反查兜底；
 * 2. 若提供标签硬件 UID，再在本地档案定位 药板 → 批次 → 药组：
 *    统计同药其他盒/板数；本机档案与标签载荷不一致时给出重写提示；
 * 3. 统一口径计算过期状态（解析失败 UNKNOWN，绝不放行）。
 */
class ReadTaggedMedicine(
    private val repository: MedicineRepository,
    private val calculateExpiry: CalculateExpiryStatus = CalculateExpiryStatus(),
) {
    suspend operator fun invoke(
        rawTagContent: String,
        tagUid: String? = null,
        today: LocalDate = LocalDate.now(),
    ): RecognitionResult {
        val raw = rawTagContent.trim()
        if (raw.isEmpty()) throw TagContentException(TagTapIssue.EMPTY, EMPTY_TAG_MESSAGE)
        val payload = NfcMedicinePayload.decode(raw)
            ?: throw TagContentException(TagTapIssue.UNSUPPORTED, NOT_MEDI_TAG_MESSAGE)
        val local = tagUid?.trim()?.takeIf { it.isNotEmpty() }?.let { uid ->
            repository.resolveByTagUid(uid)
        }
        val library = if (local != null) runCatching { repository.loadLibrary() }.getOrNull() else null
        val drugPacks = if (local != null && library != null) {
            library.packsOf(local.drug.id)
        } else {
            emptyList()
        }
        val otherPackCount = (drugPacks.size - 1).coerceAtLeast(0)
        val totalBoardCount = drugPacks.sumOf { it.boards.size }
        val boundBoardCount = drugPacks.sumOf { it.boundBoardCount }
        val mismatch = local != null && isMismatch(payload, local)
        return RecognitionResult(
            drugName = payload.name,
            spec = payload.spec,
            producer = payload.producer,
            productionDate = payload.productionDate,
            expiryDate = payload.expiryDate,
            traceCode = payload.traceCode,
            boardLabel = payload.boardLabel,
            status = calculateExpiry(payload.expiryDate, today),
            matchedDrugId = local?.drug?.id,
            matchedPackId = local?.pack?.id,
            matchedBoardId = local?.board?.id,
            matchedLocal = local != null,
            otherPackCount = otherPackCount,
            totalBoardCount = totalBoardCount,
            boundBoardCount = boundBoardCount,
            archiveMismatch = mismatch,
        )
    }

    private fun isMismatch(payload: NfcMedicinePayload, local: TaggedMedicine): Boolean {
        if (!sameText(payload.name, local.drug.name)) return true
        if (!sameText(payload.spec, local.drug.spec)) return true
        if (!sameText(payload.producer, local.drug.producer)) return true
        if (!sameText(payload.productionDate, local.pack.productionDate)) return true
        if (!sameText(payload.expiryDate, local.pack.expiryDate)) return true
        if (!sameText(payload.traceCode, local.pack.traceCode)) return true
        val expectedBoardLabel = "${local.board.index}/${local.pack.boards.size}"
        if (payload.boardLabel != null && payload.boardLabel != expectedBoardLabel) return true
        return false
    }

    private fun sameText(a: String?, b: String?): Boolean {
        val left = a?.trim()?.ifEmpty { null }
        val right = b?.trim()?.ifEmpty { null }
        return left.equals(right, ignoreCase = true)
    }

    /** 标签读取结果：载荷字段 + 过期状态 + 本地档案匹配信息。 */
    data class RecognitionResult(
        val drugName: String,
        val spec: String? = null,
        val producer: String? = null,
        val productionDate: String? = null,
        val expiryDate: String? = null,
        val traceCode: String? = null,
        val boardLabel: String? = null,
        val status: ExpiryStatus,
        /** 按 UID 命中的本地药组/批次/药板 id；未命中为 null（不一致重写直达对应药板用）。 */
        val matchedDrugId: String? = null,
        val matchedPackId: String? = null,
        val matchedBoardId: String? = null,
        /** 是否按标签 UID 在本地档案里定位到了药板。 */
        val matchedLocal: Boolean = false,
        /** 同药其他盒数（不含当前这盒）。 */
        val otherPackCount: Int = 0,
        /** 同药全部盒的总药板数。 */
        val totalBoardCount: Int = 0,
        /** 同药全部盒的已贴标签药板数。 */
        val boundBoardCount: Int = 0,
        /** 本地档案与标签载荷字段不一致，建议重写标签。 */
        val archiveMismatch: Boolean = false,
    )

    companion object {
        const val EMPTY_TAG_MESSAGE = "标签里没有药品信息，请重新录入并写入标签"
        const val NOT_MEDI_TAG_MESSAGE = "这不是 MediTag 药品标签，请确认贴的是我们的标签"
    }
}

/** 碰一碰时标签本身的可读分类：驱动识别页给出对应的一键分流动作。 */
enum class TagTapIssue {
    /** 空白标签（NDEF 文本为空）：可直接走「录入新药并写标签」。 */
    EMPTY,

    /** 有内容但不是 MediTag 自包含载荷（外来标签）：确认覆盖后同样可录入并写标。 */
    UNSUPPORTED,
}

/** 标签内容无法识别为药品载荷时抛出，携带 [issue] 供上层渲染分流按钮。 */
class TagContentException(
    val issue: TagTapIssue,
    message: String,
) : MedicineRepositoryException(message)
