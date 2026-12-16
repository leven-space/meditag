package com.meditag.data.nfc

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.Ndef
import java.nio.charset.StandardCharsets

/**
 * NFC 写入：标签只写药品 ID，详情交给云端查询（与后台单一数据源一致）。
 * 写完必须回读校验比对 ID，避免贴了空标签或写错标签仍提示成功。
 */
class NfcTagWriter {
    fun buildIdRecord(medicineId: String): NdefRecord = NdefRecord.createTextRecord("zh", medicineId)

    /**
     * 写入药品 ID 并回读校验。
     * @return true 仅当写入成功且回读到的 ID 与期望一致。
     */
    fun write(tag: Tag, medicineId: String): Boolean {
        if (medicineId.isBlank()) return false
        val ndef = Ndef.get(tag) ?: return false
        return try {
            ndef.connect()
            if (!ndef.isWritable || ndef.maxSize < MIN_SIZE_BYTES) return false
            val message = NdefMessage(arrayOf(buildIdRecord(medicineId)))
            ndef.writeNdefMessage(message)
            // 回读校验：写后立即读回首条文本记录，必须与期望 ID 完全一致
            val readBack = ndef.ndefMessage?.let { readFirstText(it) }
            medicineId == readBack
        } catch (e: Exception) {
            false
        } finally {
            try { ndef.close() } catch (_: Exception) {}
        }
    }

    /** 从 NDEF 消息首条文本记录解析纯文本（跳过 1 字节状态头 + 语言码长度）。 */
    fun readFirstText(message: NdefMessage): String? = try {
        message.records.firstOrNull()?.let { record ->
            val payload = record.payload
            if (payload.isEmpty()) return null
            val langLen = payload[0].toInt() and 0x3F
            if (payload.size <= 1 + langLen) return null
            String(payload, 1 + langLen, payload.size - 1 - langLen, StandardCharsets.UTF_8)
        }
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val MIN_SIZE_BYTES = 32
    }
}
