package com.meditag.data.local

import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.DrugMatcher
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.MedicinePhotoRef
import com.meditag.domain.model.Pack
import com.meditag.domain.model.PackInput
import com.meditag.domain.model.RegisteredPack
import com.meditag.domain.model.TaggedMedicine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * 本机药品档案存储（单机模式替代后台入库）：`<rootDir>/medicines.json` + `<rootDir>/media/medicines/`。
 * 设计见 `docs/设备端_存储方案设计.md`：
 * - 三层模型：药组 Drug → 批次 Pack（一盒）→ 药板 Board（内嵌在 Pack 中）；
 * - 新 schema `version=1`：`drugs[] + packs[]`；旧 `records[]` 格式按空档案处理，不做迁移；
 * - 每次修改在 [Mutex] 内完成「读全量 → 改 → 临时文件写入 → 重命名」原子落盘；
 * - 入库时识别照片按 `pack.id` 目录先落盘再提交索引，索引失败回滚照片目录；索引提交后清理孤儿目录；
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

    /** 读取本机药品库（药组 + 批次 + 药板 + 照片元数据），顺带清理孤儿照片目录。 */
    suspend fun loadLibrary(): MedicineLibrary = mutex.withLock {
        withContext(Dispatchers.IO) {
            val archive = read()
            mediaStore.pruneOrphans(archive.packs.map { it.id }.toSet())
            MedicineLibrary(
                drugs = archive.drugs.map { it.toDomain() },
                packs = archive.packs.sortedBy { it.createdAtEpochMs }.map { it.toDomain() },
            )
        }
    }

    /**
     * 新增一盒：按药名 + 规格 + 厂家匹配已有药组（命中则并入，否则新建药组）；
     * 识别照片按新生成的 pack.id 落盘并关联；药板槽位在写标签前再生成。
     */
    suspend fun registerPack(
        input: PackInput,
        photos: List<MedicinePhoto> = emptyList(),
    ): RegisteredPack = mutex.withLock {
        withContext(Dispatchers.IO) {
            val archive = read()
            val now = System.currentTimeMillis()
            val name = input.name.trim()
            val spec = clean(input.spec)
            val producer = clean(input.producer)
            val existingDrug = archive.drugs.firstOrNull { record ->
                DrugMatcher.sameGroup(record.toDomain(), name, spec, producer)
            }
            val drugRecord = existingDrug ?: DrugRecord(
                id = UUID.randomUUID().toString(),
                name = name,
                spec = spec,
                producer = producer,
            )
            val packId = UUID.randomUUID().toString()
            val refs = mediaStore.savePhotos(packId, photos, now)
            val packRecord = PackRecord(
                id = packId,
                drugId = drugRecord.id,
                productionDate = clean(input.productionDate),
                expiryDate = clean(input.expiryDate),
                traceCode = clean(input.traceCode),
                source = input.source.ifBlank { "manual" },
                createdAtEpochMs = now,
                photos = refs.map { it.toRecord() },
                boards = emptyList(),
            )
            val drugs = if (existingDrug == null) archive.drugs + drugRecord else archive.drugs
            val packs = archive.packs + packRecord
            try {
                write(MedicineArchive(drugs = drugs, packs = packs))
            } catch (e: Exception) {
                // 索引未提交成功：回滚本次写入的照片，避免留下孤儿目录
                mediaStore.deletePackDir(packId)
                throw e
            }
            mediaStore.pruneOrphans(packs.map { it.id }.toSet())
            RegisteredPack(drug = drugRecord.toDomain(), pack = packRecord.toDomain())
        }
    }

    /** 修改药组字段（影响同药所有盒）与批次字段；保留照片、药板与创建时间。 */
    suspend fun updatePack(drug: Drug, pack: Pack): RegisteredPack = mutex.withLock {
        withContext(Dispatchers.IO) {
            val archive = read()
            val existingDrug = archive.drugs.firstOrNull { it.id == drug.id }
                ?: throw IOException("找不到要修改的药组记录")
            val existingPack = archive.packs.firstOrNull { it.id == pack.id }
                ?: throw IOException("找不到要修改的药盒记录")
            val updatedDrug = existingDrug.copy(
                name = drug.name.trim(),
                spec = clean(drug.spec),
                producer = clean(drug.producer),
            )
            val updatedPack = existingPack.copy(
                productionDate = clean(pack.productionDate),
                expiryDate = clean(pack.expiryDate),
                traceCode = clean(pack.traceCode),
                source = pack.source.ifBlank { existingPack.source },
            )
            write(
                MedicineArchive(
                    drugs = archive.drugs.map { if (it.id == updatedDrug.id) updatedDrug else it },
                    packs = archive.packs.map { if (it.id == updatedPack.id) updatedPack else it },
                ),
            )
            RegisteredPack(drug = updatedDrug.toDomain(), pack = updatedPack.toDomain())
        }
    }

    /** 删除一盒并清理其照片目录；该盒药板绑定随记录清除，药组无剩余盒时一并删除。 */
    suspend fun deletePack(packId: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val archive = read()
            val target = archive.packs.firstOrNull { it.id == packId } ?: return@withContext false
            val remainingPacks = archive.packs.filterNot { it.id == packId }
            val remainingDrugs = archive.drugs.filterNot { drug ->
                drug.id == target.drugId && remainingPacks.none { it.drugId == drug.id }
            }
            write(MedicineArchive(drugs = remainingDrugs, packs = remainingPacks))
            mediaStore.deletePackDir(packId)
            true
        }
    }

    /**
     * 写标签前设置药板数量：按 1..count 生成缺失槽位，保留已有药板的 id/绑定；
     * 减少板数时不允许裁掉已贴标签的药板。找不到药盒返回 null。
     */
    suspend fun setBoardCount(packId: String, count: Int): Pack? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val archive = read()
            val existing = archive.packs.firstOrNull { it.id == packId } ?: return@withContext null
            if (count !in 1..Pack.MAX_BOARDS) {
                throw IllegalArgumentException("药板数量应在 1 到 ${Pack.MAX_BOARDS} 之间")
            }
            val currentBoards = existing.boards.sortedBy { it.index }
            val removedBound = currentBoards
                .filter { it.index > count && !it.nfcUid.isNullOrBlank() }
                .minOfOrNull { it.index }
            if (removedBound != null) {
                throw IllegalArgumentException("第 $removedBound 板已贴标签，药板数量不能少于 $removedBound")
            }
            val kept = currentBoards.filter { it.index <= count }.toMutableList()
            val existingIndexes = kept.map { it.index }.toSet()
            for (index in 1..count) {
                if (index !in existingIndexes) {
                    kept += BoardRecord(id = UUID.randomUUID().toString(), index = index, nfcUid = null)
                }
            }
            val updated = existing.copy(boards = kept.sortedBy { it.index })
            write(archive.copy(packs = archive.packs.map { if (it.id == packId) updated else it }))
            updated.toDomain()
        }
    }

    /**
     * 把标签 UID 绑定到指定药板：同一 UID 全局只保留最后一次绑定（从其它药板清除）；
     * 同一药板重写替换旧 UID。找不到药盒或药板返回 null。
     */
    suspend fun bindBoardTag(packId: String, boardId: String, uid: String): Pack? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val key = uid.trim()
            if (key.isEmpty()) return@withContext null
            val archive = read()
            val targetPack = archive.packs.firstOrNull { it.id == packId } ?: return@withContext null
            if (targetPack.boards.none { it.id == boardId }) return@withContext null
            val updatedPacks = archive.packs.map { pack ->
                val updatedBoards = pack.boards.map { board ->
                    when {
                        pack.id == packId && board.id == boardId -> board.copy(nfcUid = key)
                        board.nfcUid.equals(key, ignoreCase = true) -> board.copy(nfcUid = null)
                        else -> board
                    }
                }
                pack.copy(boards = updatedBoards)
            }
            write(archive.copy(packs = updatedPacks))
            updatedPacks.first { it.id == packId }.toDomain()
        }
    }

    /** 按标签 UID 定位 药板 → 批次 → 药组（忽略大小写），未绑定返回 null。 */
    suspend fun resolveByTagUid(uid: String): TaggedMedicine? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val key = uid.trim()
            if (key.isEmpty()) return@withContext null
            val archive = read()
            val match = archive.packs.asSequence()
                .flatMap { pack -> pack.boards.asSequence().map { board -> pack to board } }
                .firstOrNull { (_, board) -> board.nfcUid.equals(key, ignoreCase = true) }
                ?: return@withContext null
            val (packRecord, boardRecord) = match
            val drugRecord = archive.drugs.firstOrNull { it.id == packRecord.drugId }
                ?: return@withContext null
            TaggedMedicine(
                drug = drugRecord.toDomain(),
                pack = packRecord.toDomain(),
                board = boardRecord.toDomain(),
            )
        }
    }

    /** 按索引里的相对路径解析照片文件；路径越界或文件不存在返回 null。 */
    fun resolvePhotoFile(relativePath: String): File? = mediaStore.resolve(relativePath)

    /**
     * 删除某盒中的一张照片：校验引用确实属于该盒 → 删文件 → 原子更新索引。
     * 找不到药盒返回 null；路径不属于该盒或文件删除失败抛 [IOException]。
     */
    suspend fun deletePackPhoto(packId: String, relativePath: String): Pack? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val archive = read()
            val pack = archive.packs.firstOrNull { it.id == packId } ?: return@withContext null
            if (pack.photos.none { it.relativePath == relativePath }) {
                throw IOException("这张照片不属于该药盒")
            }
            if (!mediaStore.deletePhoto(relativePath)) throw IOException("照片文件无法删除")
            val updated = pack.copy(photos = pack.photos.filterNot { it.relativePath == relativePath })
            write(archive.copy(packs = archive.packs.map { if (it.id == packId) updated else it }))
            updated.toDomain()
        }
    }

    /** 把指定照片移到该盒照片列表首位（封面）；找不到药盒返回 null，未知路径抛 [IOException]。 */
    suspend fun setPackPhotoCover(packId: String, relativePath: String): Pack? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val archive = read()
            val pack = archive.packs.firstOrNull { it.id == packId } ?: return@withContext null
            val target = pack.photos.firstOrNull { it.relativePath == relativePath }
                ?: throw IOException("找不到这张照片")
            val reordered = listOf(target) + pack.photos.filterNot { it.relativePath == relativePath }
            val updated = pack.copy(photos = reordered)
            write(archive.copy(packs = archive.packs.map { if (it.id == packId) updated else it }))
            updated.toDomain()
        }
    }

    private fun read(): MedicineArchive {
        val file = archiveFile()
        if (!file.exists()) return MedicineArchive()
        val text = file.readText()
        if (text.isBlank()) return MedicineArchive()
        val archive = json.decodeFromString<MedicineArchive>(text)
        // 只认最新 schema；旧格式（如 records[]）按空档案处理，不做迁移
        if (archive.version != ARCHIVE_VERSION) return MedicineArchive()
        return archive
    }

    private fun write(archive: MedicineArchive) {
        val directory = archiveDir()
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("无法创建本地档案目录")
        }
        val content = json.encodeToString(archive.copy(version = ARCHIVE_VERSION))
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

    private fun clean(value: String?): String? = value?.trim()?.ifEmpty { null }

    private fun DrugRecord.toDomain() = Drug(id = id, name = name, spec = spec, producer = producer)

    private fun PackRecord.toDomain() = Pack(
        id = id,
        drugId = drugId,
        productionDate = productionDate,
        expiryDate = expiryDate,
        traceCode = traceCode,
        source = source,
        createdAtEpochMs = createdAtEpochMs,
        photos = photos.mapNotNull { it.toDomain() },
        boards = boards.sortedBy { it.index }.map { it.toDomain() },
    )

    private fun BoardRecord.toDomain() = Board(id = id, index = index, nfcUid = nfcUid)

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
        const val ARCHIVE_VERSION = 1
    }
}

@Serializable
internal data class MedicineArchive(
    val version: Int = 1,
    val drugs: List<DrugRecord> = emptyList(),
    val packs: List<PackRecord> = emptyList(),
)

@Serializable
internal data class DrugRecord(
    val id: String,
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
)

@Serializable
internal data class PackRecord(
    val id: String,
    val drugId: String,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val traceCode: String? = null,
    val source: String = "manual",
    val createdAtEpochMs: Long = 0L,
    val photos: List<StoredPhotoRecord> = emptyList(),
    val boards: List<BoardRecord> = emptyList(),
)

@Serializable
internal data class BoardRecord(
    val id: String,
    val index: Int,
    val nfcUid: String? = null,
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
