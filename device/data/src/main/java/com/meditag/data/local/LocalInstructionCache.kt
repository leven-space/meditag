package com.meditag.data.local

import com.meditag.domain.model.DrugInstruction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 说明书要点本机缓存（纯 JVM，可单测）：`<rootDir>/instruction_cache.json`。
 *
 * 说明书由 AI 实时整理，同一药品反复识别/扫码会重复请求与等待；按「追溯码优先、药名兜底」缓存 30 天，
 * 命中后离线也能展示；写入走临时文件 + 重命名原子落盘，最多保留 100 条。
 */
class LocalInstructionCache(private val rootDir: File) {

    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 命中未过期缓存返回说明书；未命中或已过期返回 null。 */
    suspend fun get(key: String, nowMs: Long = System.currentTimeMillis()): DrugInstruction? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val record = read().records.firstOrNull { it.key == key } ?: return@withContext null
            if (nowMs - record.storedAtMs > TTL_MS) return@withContext null
            record.toDomain()
        }
    }

    /** 写入/覆盖缓存并清理过期条目，只保留最近 [MAX_ENTRIES] 条。 */
    suspend fun put(key: String, instruction: DrugInstruction, nowMs: Long = System.currentTimeMillis()) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val fresh = read().records
                    .filter { it.key != key && nowMs - it.storedAtMs <= TTL_MS }
                    .plus(CachedInstructionRecord.from(key, instruction, nowMs))
                    .sortedByDescending { it.storedAtMs }
                    .take(MAX_ENTRIES)
                write(CacheArchive(records = fresh))
            }
        }
    }

    private fun read(): CacheArchive {
        val file = archiveFile()
        if (!file.exists()) return CacheArchive()
        return runCatching {
            val text = file.readText()
            if (text.isBlank()) CacheArchive() else json.decodeFromString<CacheArchive>(text)
        }.getOrDefault(CacheArchive())
    }

    private fun write(archive: CacheArchive) {
        val directory = archiveDir()
        if (!directory.exists() && !directory.mkdirs()) return
        val content = json.encodeToString(archive)
        val target = archiveFile()
        val temp = File(directory, "$FILE_NAME.tmp")
        temp.writeText(content)
        if (temp.renameTo(target)) return
        if (target.exists() && target.delete() && temp.renameTo(target)) return
        target.writeText(content)
        temp.delete()
    }

    private fun archiveDir(): File = rootDir

    private fun archiveFile(): File = File(archiveDir(), FILE_NAME)

    companion object {
        const val TTL_MS = 30L * 24 * 60 * 60 * 1000
        const val MAX_ENTRIES = 100
        private const val FILE_NAME = "instruction_cache.json"

        /** 缓存键：追溯码优先（更精确），否则规范化药名。 */
        fun keyOf(name: String?, code: String?): String? {
            val trimmedCode = code?.trim().orEmpty()
            if (trimmedCode.isNotEmpty()) return "code:$trimmedCode"
            val normalizedName = name?.trim()?.lowercase().orEmpty()
            return normalizedName.takeIf { it.isNotEmpty() }?.let { "name:$it" }
        }
    }
}

@Serializable
private data class CacheArchive(
    val version: Int = 1,
    val records: List<CachedInstructionRecord> = emptyList(),
)

@Serializable
private data class CachedInstructionRecord(
    val key: String,
    val storedAtMs: Long,
    val name: String? = null,
    val genericName: String? = null,
    val spec: String? = null,
    val manufacturer: String? = null,
    val approvalNumber: String? = null,
    val indications: String? = null,
    val usage: String? = null,
    val adverseReactions: String? = null,
    val contraindications: String? = null,
    val precautions: String? = null,
    val storage: String? = null,
    val confidence: Float = 0f,
    val source: String = DrugInstruction.SOURCE_AI_GENERATED,
) {
    fun toDomain(): DrugInstruction = DrugInstruction(
        name = name,
        genericName = genericName,
        spec = spec,
        manufacturer = manufacturer,
        approvalNumber = approvalNumber,
        indications = indications,
        usage = usage,
        adverseReactions = adverseReactions,
        contraindications = contraindications,
        precautions = precautions,
        storage = storage,
        confidence = confidence,
        source = source,
    )

    companion object {
        fun from(key: String, instruction: DrugInstruction, nowMs: Long): CachedInstructionRecord =
            CachedInstructionRecord(
                key = key,
                storedAtMs = nowMs,
                name = instruction.name,
                genericName = instruction.genericName,
                spec = instruction.spec,
                manufacturer = instruction.manufacturer,
                approvalNumber = instruction.approvalNumber,
                indications = instruction.indications,
                usage = instruction.usage,
                adverseReactions = instruction.adverseReactions,
                contraindications = instruction.contraindications,
                precautions = instruction.precautions,
                storage = instruction.storage,
                confidence = instruction.confidence,
                source = instruction.source,
            )
    }
}
