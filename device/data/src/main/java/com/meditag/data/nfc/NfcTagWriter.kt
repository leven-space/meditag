package com.meditag.data.nfc

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.Ndef
import java.nio.charset.StandardCharsets

/**
 * NFC 标签读写（v3.5）：标签内**只写自身 UID**，不写药名/效期等业务数据；
 * 服务端按 uid → pack → medicine 反查，详情与效期一律实时请求云端。
 * 写完必须回读校验，避免贴了空标签或写错标签仍提示成功。
 */
class NfcTagWriter {

    /** 标签硬件 UID，大写十六进制（如 04A1B2C3），与后台 NfcTag.uid 口径一致。 */
    fun uidOf(tag: Tag): String = tag.id.joinToString("") { "%02X".format(it) }

    /**
     * 把标签自身 UID 写入 NDEF 文本记录并回读校验。
     * @return true 仅当写入成功且回读内容与 UID 完全一致。
     */
    fun writeSelfUid(tag: Tag): Boolean = writeText(tag, uidOf(tag))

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

    private fun writeText(tag: Tag, text: String): Boolean {
        if (text.isBlank()) return false
        val ndef = Ndef.get(tag) ?: return false
        return try {
            ndef.connect()
            if (!ndef.isWritable || ndef.maxSize < MIN_SIZE_BYTES) return false
            val message = NdefMessage(arrayOf(NdefRecord.createTextRecord("en", text)))
            ndef.writeNdefMessage(message)
            // 回读校验：写后立即读回首条文本记录，必须与期望 UID 完全一致
            text == ndef.ndefMessage?.let { readFirstText(it) }
        } catch (e: Exception) {
            false
        } finally {
            try { ndef.close() } catch (_: Exception) {}
        }
    }

    private companion object {
        const val MIN_SIZE_BYTES = 32
    }
}
