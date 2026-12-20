package com.meditag.domain.nfc

import com.meditag.domain.model.Medicine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * NFC 标签自包含载荷（中文 JSON，UTF-8）：
 * `{"v":1,"n":"阿托伐他汀钙片","p":"2025-03","e":"2027-03","t":"6901234567890"}`
 *
 * 单机模式没有后台可按 UID 反查，因此把「药名 + 生产日期 + 有效期至 + 追溯码」直接写进标签；
 * 碰一碰时仅凭标签内容即可展示并播报（换机、清数据后仍可读）。历史只写 UID 的标签仍走本地档案反查兜底。
 */
data class NfcMedicinePayload(
    val name: String,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val traceCode: String? = null,
) {

    /** 编码为紧凑 JSON 文本；药名为空或过长（解码端会拒收）时抛 [IllegalArgumentException]。 */
    fun encode(): String {
        val safeName = name.trim()
        require(safeName.isNotEmpty()) { "药品名称不能为空" }
        require(safeName.length <= MAX_NAME_LENGTH) { "药品名称过长，无法写入标签" }
        return json.encodeToString(
            WirePayload(
                v = VERSION,
                n = safeName,
                p = clean(productionDate),
                e = clean(expiryDate),
                t = clean(traceCode),
            ),
        )
    }

    /** 还原为领域药品（仅用于碰一碰展示与播报，不落库）。 */
    fun toMedicine(uid: String? = null): Medicine = Medicine(
        id = uid?.trim()?.takeIf { it.isNotEmpty() } ?: "nfc-tag",
        name = name,
        productionDate = productionDate,
        expiryDate = expiryDate,
        nfcUid = uid?.trim()?.takeIf { it.isNotEmpty() },
        source = SOURCE_TAG,
        traceCode = traceCode,
    )

    private fun clean(value: String?): String? = value?.trim()?.ifEmpty { null }

    companion object {
        const val VERSION = 1
        const val SOURCE_TAG = "nfc_tag"
        const val MAX_NAME_LENGTH = 120
        const val MAX_TRACE_LENGTH = 64
        private const val MAX_ENCODED_CHARS = 1024

        private val DATE_PATTERN = Regex("""^\d{4}-\d{2}(-\d{2})?$""")

        private val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        fun fromMedicine(medicine: Medicine): NfcMedicinePayload = NfcMedicinePayload(
            name = medicine.name,
            productionDate = medicine.productionDate,
            expiryDate = medicine.expiryDate,
            traceCode = medicine.traceCode,
        )

        /**
         * 尝试把 NDEF 文本解析为本载荷。
         * 非本格式（如历史标签里的纯 UID、其它 NDEF 文本）或字段非法时返回 null，由调用方走 UID 反查兜底。
         */
        fun decode(raw: String?): NfcMedicinePayload? {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty() || text.length > MAX_ENCODED_CHARS || !text.startsWith("{")) return null
            val wire = runCatching { json.decodeFromString<WirePayload>(text) }.getOrNull() ?: return null
            if (wire.v != VERSION) return null
            val safeName = wire.n.trim()
            if (safeName.isEmpty() || safeName.length > MAX_NAME_LENGTH) return null
            val productionDate = wire.p?.trim()?.takeIf { DATE_PATTERN.matches(it) }
            val expiryDate = wire.e?.trim()?.takeIf { DATE_PATTERN.matches(it) }
            val traceCode = wire.t?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_TRACE_LENGTH }
            return NfcMedicinePayload(
                name = safeName,
                productionDate = productionDate,
                expiryDate = expiryDate,
                traceCode = traceCode,
            )
        }
    }

    @Serializable
    private data class WirePayload(
        val v: Int,
        val n: String,
        val p: String? = null,
        val e: String? = null,
        val t: String? = null,
    )
}
