package com.meditag.data.nfc

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.Ndef
import com.meditag.domain.model.TagUid
import java.nio.charset.StandardCharsets

/** 单张标签的写入结果：uid 为硬件 UID，ok 仅在「写入成功且回读一致」时为 true。 */
data class NfcWriteResult(
    val uid: String,
    val ok: Boolean,
    val message: String? = null,
)

/**
 * NFC 写入（契约 §0 铁律）：标签内**只写自身 UID**，不写药名/效期等业务数据；
 * 碰一碰时读到 UID 后由云端实时反查「UID → 板 → 批次」。
 * 写完必须回读校验：回读内容与硬件 UID 不一致即视为写失败，避免贴了空标签仍提示成功。
 */
class NfcTagWriter {

    /** 读标签硬件 UID（大写十六进制无分隔符），碰一碰与写入共用。 */
    fun uidOf(tag: Tag): String = TagUid.fromBytes(tag.id)

    fun buildUidRecord(uid: String): NdefRecord = NdefRecord.createTextRecord("zh", uid)

    /**
     * 把标签自身 UID 写入 NDEF 并回读校验。
     * @return ok=true 仅当写入成功且回读到的文本与硬件 UID 完全一致。
     */
    fun write(tag: Tag): NfcWriteResult {
        val uid = uidOf(tag)
        if (uid.isBlank()) {
            return NfcWriteResult(uid = "", ok = false, message = "没读到标签编号，请重新贴一下")
        }
        val ndef = Ndef.get(tag)
            ?: return NfcWriteResult(uid, false, "这张标签不能用，请换一张")
        return try {
            ndef.connect()
            if (!ndef.isWritable) {
                return NfcWriteResult(uid, false, "标签被锁定了，请换一张")
            }
            if (ndef.maxSize < MIN_SIZE_BYTES) {
                return NfcWriteResult(uid, false, "标签容量太小，请换一张")
            }
            ndef.writeNdefMessage(NdefMessage(arrayOf(buildUidRecord(uid))))
            // 回读校验：写后立即读回首条文本记录，必须与硬件 UID 完全一致
            val readBack = ndef.ndefMessage?.let { readFirstText(it) }
            if (uid == readBack) {
                NfcWriteResult(uid, true)
            } else {
                NfcWriteResult(uid, false, "标签写入校验没通过，请再贴一次")
            }
        } catch (e: Exception) {
            NfcWriteResult(uid, false, "标签写坏了，请换一张再试")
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
