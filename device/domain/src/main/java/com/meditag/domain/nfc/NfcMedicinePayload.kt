package com.meditag.domain.nfc

import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.Pack
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * NFC 标签自包含载荷（中文 JSON，UTF-8，只保留最新协议）：
 * `{"v":1,"n":"阿托伐他汀钙片","s":"20mg","m":"辉瑞制药","p":"2025-03","e":"2027-03","t":"6901234567890","b":"1/3"}`
 *
 * 单机模式没有后台可按 UID 反查，因此每块药板都写入完整药品信息 + 板号（`b` = 当前板/总板数）；
 * 碰一碰仅凭标签内容即可展示并播报（药盒丢失、换机、清数据后仍可读）。
 * 解码只认本版本，非本格式或字段非法返回 null（由调用方提示「不是 MediTag 标签」，不做 UID 反查兜底）。
 */
data class NfcMedicinePayload(
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val traceCode: String? = null,
    /** 药板号：`当前板/总板数`，如 `1/3`。 */
    val boardLabel: String? = null,
) {

    /** 编码为紧凑 JSON 文本（完整字段）；药名为空或过长时抛 [IllegalArgumentException]。 */
    fun encode(): String = encodeCandidates().first()

    /**
     * 按容量从大到小的编码候选：
     * 1. 完整字段；
     * 2. 省略厂家 `m`；
     * 3. 同时省略厂家 `m` 与板号 `b`。
     *
     * 始终保留 `n/s/p/e/t`，供写入前按标签实际 NDEF 容量选择能放下的最大版本。
     */
    fun encodeCandidates(): List<String> {
        val safeName = name.trim()
        require(safeName.isNotEmpty()) { "药品名称不能为空" }
        require(safeName.length <= MAX_NAME_LENGTH) { "药品名称过长，无法写入标签" }
        val safeSpec = clean(spec)?.takeIf { it.length <= MAX_SPEC_LENGTH }
        val safeProducer = clean(producer)?.takeIf { it.length <= MAX_PRODUCER_LENGTH }
        val safeProduction = clean(productionDate)
        val safeExpiry = clean(expiryDate)
        val safeTrace = clean(traceCode)?.takeIf { it.length <= MAX_TRACE_LENGTH }
        val safeBoard = validBoardLabel(boardLabel)
        val full = encodeWire(safeName, safeSpec, safeProducer, safeProduction, safeExpiry, safeTrace, safeBoard)
        val withoutProducer =
            encodeWire(safeName, safeSpec, null, safeProduction, safeExpiry, safeTrace, safeBoard)
        val minimal = encodeWire(safeName, safeSpec, null, safeProduction, safeExpiry, safeTrace, null)
        return listOf(full, withoutProducer, minimal).distinct()
    }

    private fun encodeWire(
        name: String,
        spec: String?,
        producer: String?,
        productionDate: String?,
        expiryDate: String?,
        traceCode: String?,
        boardLabel: String?,
    ): String = json.encodeToString(
        WirePayload(
            v = VERSION,
            n = name,
            s = spec,
            m = producer,
            p = productionDate,
            e = expiryDate,
            t = traceCode,
            b = boardLabel,
        ),
    )

    private fun clean(value: String?): String? = value?.trim()?.ifEmpty { null }

    companion object {
        const val VERSION = 1
        const val MAX_NAME_LENGTH = 120
        const val MAX_SPEC_LENGTH = 80
        const val MAX_PRODUCER_LENGTH = 80
        const val MAX_TRACE_LENGTH = 64
        private const val MAX_ENCODED_CHARS = 1024

        private val DATE_PATTERN = Regex("""^\d{4}-\d{2}(-\d{2})?$""")
        private val BOARD_PATTERN = Regex("""^([1-9]\d*)/([1-9]\d*)$""")

        private val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        private fun validBoardLabel(value: String?): String? {
            val text = value?.trim()?.ifEmpty { null } ?: return null
            val match = BOARD_PATTERN.matchEntire(text) ?: return null
            val index = match.groupValues[1].toIntOrNull() ?: return null
            val total = match.groupValues[2].toIntOrNull() ?: return null
            return text.takeIf { total >= 1 && index in 1..total }
        }

        /** 从药组 + 批次（盒）+ 指定药板生成完整载荷；未指定药板时不带板号。 */
        fun fromPack(drug: Drug, pack: Pack, board: Board? = null): NfcMedicinePayload = NfcMedicinePayload(
            name = drug.name,
            spec = drug.spec,
            producer = drug.producer,
            productionDate = pack.productionDate,
            expiryDate = pack.expiryDate,
            traceCode = pack.traceCode,
            boardLabel = board?.let { "${it.index}/${pack.boards.size}" },
        )

        /**
         * 尝试把 NDEF 文本解析为本载荷；非本版本（含空文本、旧协议、纯 UID 文本）或字段非法时返回 null。
         */
        fun decode(raw: String?): NfcMedicinePayload? {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty() || text.length > MAX_ENCODED_CHARS || !text.startsWith("{")) return null
            val wire = runCatching { json.decodeFromString<WirePayload>(text) }.getOrNull() ?: return null
            if (wire.v != VERSION) return null
            val safeName = wire.n.trim()
            if (safeName.isEmpty() || safeName.length > MAX_NAME_LENGTH) return null
            val spec = wire.s?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_SPEC_LENGTH }
            val producer = wire.m?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_PRODUCER_LENGTH }
            val productionDate = wire.p?.trim()?.takeIf { DATE_PATTERN.matches(it) }
            val expiryDate = wire.e?.trim()?.takeIf { DATE_PATTERN.matches(it) }
            val traceCode = wire.t?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_TRACE_LENGTH }
            val boardLabel = validBoardLabel(wire.b)
            return NfcMedicinePayload(
                name = safeName,
                spec = spec,
                producer = producer,
                productionDate = productionDate,
                expiryDate = expiryDate,
                traceCode = traceCode,
                boardLabel = boardLabel,
            )
        }
    }

    @Serializable
    private data class WirePayload(
        val v: Int,
        val n: String,
        val s: String? = null,
        val m: String? = null,
        val p: String? = null,
        val e: String? = null,
        val t: String? = null,
        val b: String? = null,
    )
}
