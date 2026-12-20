package com.meditag.data.local

import android.content.Context
import com.meditag.domain.model.Medicine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 本机药品档案存储（单机模式替代后台入库）：`filesDir/meditag/medicines.json`。
 * - 每次修改在 [Mutex] 内完成「读全量 → 改 → 临时文件写入 → 重命名」原子落盘；
 * - IO 异常向上抛出 [IOException]，由仓储包装成面向用户的领域异常；
 * - 不联网、不缓存远程数据、不做补报队列。
 */
@Singleton
class LocalMedicineStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 新增一条药品档案并关联实物板 id。 */
    suspend fun add(medicine: Medicine, packId: String): Unit = mutex.withLock {
        withContext(Dispatchers.IO) {
            val records = read().toMutableList()
            records.add(medicine.toRecord(packId, System.currentTimeMillis()))
            write(records)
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

    /** 列出全部档案（按创建时间升序），供调试/后续库存页使用。 */
    suspend fun list(): List<Medicine> = mutex.withLock {
        withContext(Dispatchers.IO) {
            read().sortedBy { it.createdAtEpochMs }.map { it.toDomain() }
        }
    }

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
        val content = json.encodeToString(MedicineArchive(records = records))
        val target = archiveFile()
        val temp = File(directory, "$FILE_NAME.tmp")
        temp.writeText(content)
        if (temp.renameTo(target)) return
        // 某些文件系统 rename 不能覆盖已有文件：先删旧文件再重命名，仍失败则直接覆盖写
        if (target.exists() && target.delete() && temp.renameTo(target)) return
        target.writeText(content)
        temp.delete()
    }

    private fun archiveDir(): File = File(context.filesDir, DIR_NAME)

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
    )

    private companion object {
        const val DIR_NAME = "meditag"
        const val FILE_NAME = "medicines.json"
    }
}

@Serializable
internal data class MedicineArchive(
    val version: Int = 1,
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
)
