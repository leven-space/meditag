package com.meditag.data.nfc

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import java.nio.charset.StandardCharsets

/**
 * NFC 标签读写（单机模式）：
 * 标签内写入自包含的药品载荷（[com.meditag.domain.nfc.NfcMedicinePayload]）或历史 UID 文本；
 * 写入前检查容量、写入后必须回读校验，避免贴了空标签或内容不完整仍提示成功。
 * 未格式化的空白标签自动尝试 NDEF 格式化后写入。
 */
class NfcTagWriter {

    /** 写入结果：成功，或带老人可读原因的失败。 */
    sealed interface NfcWriteOutcome {
        data object Ok : NfcWriteOutcome
        data class Failed(val message: String) : NfcWriteOutcome
    }

    /** 标签硬件 UID，大写十六进制（如 04A1B2C3），用于本地档案绑定。 */
    fun uidOf(tag: Tag): String = tag.id.joinToString("") { "%02X".format(it) }

    /** 读取标签 NDEF 首条文本记录；标签不支持 NDEF、无消息或读取异常返回 null。 */
    fun readNdefText(tag: Tag): String? {
        val ndef = Ndef.get(tag) ?: return null
        return try {
            ndef.connect()
            ndef.ndefMessage?.let(::readFirstText)
        } catch (e: Exception) {
            null
        } finally {
            closeQuietly(ndef)
        }
    }

    /**
     * 把文本写入 NDEF 文本记录并回读校验。
     * 失败原因区分：标签不支持 / 只读 / 容量不足 / 写入异常 / 回读不一致。
     */
    fun writeText(tag: Tag, text: String): NfcWriteOutcome {
        if (text.isBlank()) return NfcWriteOutcome.Failed("标签内容为空，请重新录入")
        val message = NdefMessage(arrayOf(NdefRecord.createTextRecord(LANGUAGE_CODE, text)))
        val ndef = Ndef.get(tag) ?: return formatAndWrite(tag, message, text)
        return try {
            ndef.connect()
            when {
                !ndef.isWritable -> NfcWriteOutcome.Failed("这张标签是只读的，请换一张可写标签")
                message.toByteArray().size > ndef.maxSize ->
                    NfcWriteOutcome.Failed("标签容量不够，请换大容量标签（NTAG215/216）")
                else -> {
                    ndef.writeNdefMessage(message)
                    val readBack = ndef.ndefMessage?.let(::readFirstText)
                    if (readBack == text) {
                        NfcWriteOutcome.Ok
                    } else {
                        NfcWriteOutcome.Failed("标签回读校验失败，请重试")
                    }
                }
            }
        } catch (e: Exception) {
            NfcWriteOutcome.Failed("标签写入失败，请换个标签或重试")
        } finally {
            closeQuietly(ndef)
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

    /** 出厂空白标签：先 NDEF 格式化并写入，再回读校验。 */
    private fun formatAndWrite(tag: Tag, message: NdefMessage, expected: String): NfcWriteOutcome {
        val formatable = NdefFormatable.get(tag)
            ?: return NfcWriteOutcome.Failed("这张标签不支持写入，请换一张 NFC 标签")
        val formatOutcome = try {
            formatable.connect()
            formatable.format(message)
            NfcWriteOutcome.Ok
        } catch (e: Exception) {
            NfcWriteOutcome.Failed("标签写入失败，请换个标签或重试")
        } finally {
            closeQuietly(formatable)
        }
        if (formatOutcome !is NfcWriteOutcome.Ok) return formatOutcome
        return if (readNdefText(tag) == expected) {
            NfcWriteOutcome.Ok
        } else {
            NfcWriteOutcome.Failed("标签回读校验失败，请重试")
        }
    }

    private fun closeQuietly(closeable: AutoCloseable?) {
        try {
            closeable?.close()
        } catch (_: Exception) {
            // 断开连接失败无需打扰用户
        }
    }

    private companion object {
        const val LANGUAGE_CODE = "zh"
    }
}
