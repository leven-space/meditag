package com.meditag.data.local

import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.MedicinePhotoRef
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/**
 * 药品识别照片的本地存储（纯 JVM，可单测）：
 * 根目录 `<rootDir>/media/medicines/<medicineId>/<face>_<photoId>.jpg`。
 *
 * 只接收确认入库时关联的已处理 JPEG（≤8MB、按面去重、最多 6 张）；写入先落 `.tmp` 再重命名，
 * 失败由调用方回滚目录；对外只暴露相对路径，读取时做目录穿越校验。
 */
internal class LocalMedicineMediaStore(private val rootDir: File) {

    private val mediaRoot: File get() = File(rootDir, MEDIA_DIR)

    /**
     * 把本次入库关联的识别照片写入 `media/medicines/<medicineId>/`，返回元数据列表。
     * 同一 medicineId 重复入库时覆盖旧目录；任一照片不合法会抛 [IOException] 且不留下文件。
     */
    fun savePhotos(
        medicineId: String,
        photos: List<MedicinePhoto>,
        nowEpochMs: Long,
    ): List<MedicinePhotoRef> {
        if (photos.isEmpty()) return emptyList()
        val safeId = safeSegment(medicineId)
        // 普通照片按面去重；视频抽帧带语义标签（如「正面停留」「旋转中（约 90°）」），按标签去重
        val selected = photos.take(MAX_PHOTOS).distinctBy { it.label ?: it.face.name }
        selected.forEach(::validate)

        val dir = File(mediaRoot, safeId)
        if (dir.exists() && !dir.deleteRecursively()) throw IOException("无法清理旧照片目录")
        if (!dir.mkdirs()) throw IOException("无法创建照片目录")

        val refs = mutableListOf<MedicinePhotoRef>()
        try {
            selected.forEach { photo ->
                val photoId = UUID.randomUUID().toString()
                val fileName = "${photo.face.name.lowercase()}_$photoId.jpg"
                val target = File(dir, fileName)
                val temp = File(dir, "$fileName.tmp")
                temp.writeBytes(photo.bytes)
                if (!temp.renameTo(target)) {
                    temp.delete()
                    throw IOException("照片写入失败")
                }
                refs += MedicinePhotoRef(
                    id = photoId,
                    face = photo.face,
                    relativePath = "$MEDIA_DIR/$safeId/$fileName",
                    mimeType = MIME_JPEG,
                    sizeBytes = photo.bytes.size.toLong(),
                    sha256 = sha256Hex(photo.bytes),
                    createdAtEpochMs = nowEpochMs,
                    label = photo.label,
                    capturedAtMs = photo.capturedAtMs,
                )
            }
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
        return refs
    }

    /** 删除某种药品的全部照片目录（入库回滚/未来删除档案时使用）。 */
    fun deleteMedicineDir(medicineId: String) {
        val safeId = runCatching { safeSegment(medicineId) }.getOrNull() ?: return
        val dir = File(mediaRoot, safeId)
        if (dir.exists()) dir.deleteRecursively()
    }

    /** 把索引里的相对路径解析为实际文件；路径越界或文件不存在返回 null。 */
    fun resolve(relativePath: String): File? {
        val root = mediaRoot.canonicalFile
        val candidate = File(rootDir, relativePath).canonicalFile
        val rootPrefix = root.path + File.separator
        if (!candidate.path.startsWith(rootPrefix)) return null
        return candidate.takeIf { it.isFile }
    }

    /** 清理 media/medicines 下未被任何档案引用的孤儿目录（崩溃残留/历史垃圾）。 */
    fun pruneOrphans(validMedicineIds: Set<String>) {
        val dirs = mediaRoot.listFiles { file -> file.isDirectory } ?: return
        val valid = validMedicineIds.mapNotNull { runCatching { safeSegment(it) }.getOrNull() }.toSet()
        dirs.forEach { dir ->
            if (dir.name !in valid) dir.deleteRecursively()
        }
    }

    private fun validate(photo: MedicinePhoto) {
        val bytes = photo.bytes
        if (bytes.isEmpty()) throw IOException("识别图片为空")
        if (bytes.size > MAX_PHOTO_BYTES) throw IOException("识别图片过大")
        val isJpeg = bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        if (!isJpeg) throw IOException("识别图片不是 JPEG 格式")
    }

    private fun safeSegment(raw: String): String {
        val value = raw.trim()
        val valid = value.isNotEmpty() && value.all { it.isLetterOrDigit() || it == '-' || it == '_' }
        if (!valid) throw IOException("药品编号不合法")
        return value
    }

    /** 十六进制查表：避免对每字节做 String.format，数 MB 照片哈希快一个数量级。 */
    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        for (index in digest.indices) {
            val value = digest[index].toInt() and 0xFF
            out[index * 2] = HEX_DIGITS[value ushr 4]
            out[index * 2 + 1] = HEX_DIGITS[value and 0x0F]
        }
        return String(out)
    }

    companion object {
        const val MEDIA_DIR = "media/medicines"
        const val MAX_PHOTOS = 6
        const val MAX_PHOTO_BYTES = 8 * 1024 * 1024
        const val MIME_JPEG = "image/jpeg"
        private const val HEX_DIGITS = "0123456789abcdef"
    }
}
