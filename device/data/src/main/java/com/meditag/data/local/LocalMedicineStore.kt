package com.meditag.data.local

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.MedicinePhotoRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * 本机药品档案存储（单机模式替代后台入库）：`<rootDir>/medicines.json` + `<rootDir>/media/medicines/`。
 * 设计见 `docs/设备端_存储方案设计.md`：
 * - 每次修改在 [Mutex] 内完成「读全量 → 改 → 临时文件写入 → 重命名」原子落盘；
 * - 入库时识别照片先落盘再提交索引，索引失败回滚照片目录；索引提交后清理孤儿目录；
 * - schema v2 新增 `photos[]`，读取兼容 v1（无照片字段）；
 * - IO 异常向上抛出 [IOException]，由仓储包装成面向用户的领域异常；
 * - 不联网、不缓存远程数据、不做补报队列。
 */
class LocalMedicineStore(private val rootDir: File) {

    private val mutex = Mutex()
    private val mediaStore = LocalMedicineMediaStore(rootDir)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 新增/覆盖一条药品档案并关联实物板 id 与识别照片；返回带照片元数据的档案。 */
    suspend fun add(
        medicine: Medicine,
        packId: String,
        photos: List<MedicinePhoto> = emptyList(),
    ): Medicine = mutex.withLock {
        withContext(Dispatchers.IO) {
            val existing = read().filterNot { it.id == medicine.id }
            val now = System.currentTimeMillis()
            val refs = mediaStore.savePhotos(medicine.id, photos, now)
            val record = medicine.copy(photos = refs).toRecord(packId, now)
            val records = existing + record
            try {
                write(records)
            } catch (e: Exception) {
                // 索引未提交成功：回滚本次写入的照片，避免留下孤儿目录
                mediaStore.deleteMedicineDir(medicine.id)
                throw e
            }
            mediaStore.pruneOrphans(records.map { it.id }.toSet())
            record.toDomain()
        }
    }

    /** 把标签 UID 绑定到 packId 对应记录；同一 UID 只保留最后一次绑定。找不到 packId 返回 false。 */
    suspend fun bindTag(uid: String, packId: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val records = read()
            if (records.none { it.packId == packId }) return@withContext false
            val updated = records.map { record ->
                when {
                    record.packId == packId -> record.copy(nfcUid = uid)
                    record.nfcUid.equals(uid, ignoreCase = true) -> record.copy(nfcUid = null)
                    else -> record
                }
            }
            write(updated)
            true
        }
    }

    /** 按标签 UID 查档案（忽略大小写），未绑定返回 null。 */
    suspend fun findByUid(uid: String): Medicine? = mutex.withLock {
        withContext(Dispatchers.IO) {
            read().firstOrNull { it.nfcUid.equals(uid, ignoreCase = true) }?.toDomain()
        }
    }

    /** 列出全部档案（按创建时间升序），顺带清理孤儿照片目录，供调试/后续库存页使用。 */
    suspend fun list(): List<Medicine> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val records = read()
            mediaStore.pruneOrphans(records.map { it.id }.toSet())
            records.sortedBy { it.createdAtEpochMs }.map { it.toDomain() }
        }
    }

    /** 按索引里的相对路径解析照片文件；路径越界或文件不存在返回 null。 */
    fun resolvePhotoFile(relativePath: String): File? = mediaStore.resolve(relativePath)

    private fun read(): List<MedicineRecord> {
        val file = archiveFile()
        if (!file.exists()) return emptyList()
        val text = file.readText()
        if (text.isBlank()) return emptyList()
        return json.decodeFromString<MedicineArchive>(text).records
    }

    private fun write(records: List<MedicineRecord>) {
        val directory = archiveDir()
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("无法创建本地档案目录")
        }
        val content = json.encodeToString(MedicineArchive(version = ARCHIVE_VERSION, records = records))
        val target = archiveFile()
        val temp = File(directory, "$FILE_NAME.tmp")
        temp.writeText(content)
        if (temp.renameTo(target)) return
        // 某些文件系统 rename 不能覆盖已有文件：先删旧文件再重命名，仍失败则直接覆盖写
        if (target.exists() && target.delete() && temp.renameTo(target)) return
        target.writeText(content)
        temp.delete()
    }

    private fun archiveDir(): File = rootDir

    private fun archiveFile(): File = File(archiveDir(), FILE_NAME)

    private fun Medicine.toRecord(packId: String, createdAtEpochMs: Long) = MedicineRecord(
        id = id,
        packId = packId,
        name = name,
        spec = spec,
        producer = producer,
        productionDate = productionDate,
        expiryDate = expiryDate,
        traceCode = traceCode,
        nfcUid = nfcUid,
        familyId = familyId,
        source = source,
        createdAtEpochMs = createdAtEpochMs,
        photos = photos.map { it.toRecord() },
    )

    private fun MedicineRecord.toDomain() = Medicine(
        id = id,
        name = name,
        spec = spec,
        producer = producer,
        productionDate = productionDate,
        expiryDate = expiryDate,
        nfcUid = nfcUid,
        familyId = familyId,
        source = source,
        traceCode = traceCode,
        photos = photos.mapNotNull { it.toDomain() },
    )

    private fun MedicinePhotoRef.toRecord() = StoredPhotoRecord(
        id = id,
        face = face.name,
        relativePath = relativePath,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        createdAtEpochMs = createdAtEpochMs,
        label = label,
        capturedAtMs = capturedAtMs,
    )

    private fun StoredPhotoRecord.toDomain(): MedicinePhotoRef? {
        val parsedFace = MedicineFace.entries.firstOrNull { it.name == face } ?: return null
        return MedicinePhotoRef(
            id = id,
            face = parsedFace,
            relativePath = relativePath,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            sha256 = sha256,
            createdAtEpochMs = createdAtEpochMs,
            label = label,
            capturedAtMs = capturedAtMs,
        )
    }

    private companion object {
        const val FILE_NAME = "medicines.json"
        const val ARCHIVE_VERSION = 2
    }
}

@Serializable
internal data class MedicineArchive(
    val version: Int = 2,
    val records: List<MedicineRecord> = emptyList(),
)

@Serializable
internal data class MedicineRecord(
    val id: String,
    val packId: String,
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val traceCode: String? = null,
    val nfcUid: String? = null,
    val familyId: String? = null,
    val source: String = "manual",
    val createdAtEpochMs: Long = 0L,
    val photos: List<StoredPhotoRecord> = emptyList(),
)

@Serializable
internal data class StoredPhotoRecord(
    val id: String,
    val face: String,
    val relativePath: String,
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L,
    val sha256: String? = null,
    val createdAtEpochMs: Long = 0L,
    /** 视频抽帧语义标签（如「正面停留」）；普通照片为空。 */
    val label: String? = null,
    /** 视频抽帧在视频内的时间戳毫秒；普通照片为空。 */
    val capturedAtMs: Long? = null,
)
