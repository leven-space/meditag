package com.meditag.data.remote

import com.meditag.data.BuildConfig
import com.meditag.domain.model.IdentitySource
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineBatch
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePack
import com.meditag.domain.model.NfcTag
import com.meditag.domain.model.PackStatus
import com.meditag.domain.model.RecognitionReport
import com.meditag.domain.model.ResolvedTag
import com.meditag.domain.model.TagWriteStatus
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

/**
 * 联调配置：全部来自构建配置，源码里不出现任何地址与 Token 常量。
 * 基址取 gradle property `meditag.apiBaseUrl` 或环境变量 `MEDITAG_API_BASE_URL`，缺省为局域网默认地址；
 * Token 取 `meditag.apiToken` / `MEDITAG_API_TOKEN`，为空表示内网未启用鉴权。
 */
object ApiConfig {
    val BASE_URL: String = BuildConfig.API_BASE_URL.trimEnd('/') + "/"
    val API_TOKEN: String = BuildConfig.API_TOKEN
}

/**
 * 与 docs/contracts/api.md v2（批次 / 板 / 标签三层）对齐的设备侧 API。
 * 全部实时请求，失败即提示重试：无离线缓存、无补报队列。旧的 `GET /medicines/{id}` 两步识别已作废。
 */
interface MeditagApi {

    /** 碰一碰核心：UID → 板 → 批次 + 过期判断，一次请求（契约 §3.4）。 */
    @GET("api/v1/resolve")
    suspend fun resolve(@Query("uid") uid: String): ResolveResponseDto

    /** 多板建档：1 批次 + N 板 + N 标签一次事务（契约 §3.1）。 */
    @POST("api/v1/medicines")
    suspend fun registerBatch(@Body body: MedicineRequestDto): MedicineDetailResponseDto

    /** 识别记录上报（契约 §3.8）。 */
    @POST("api/v1/recognitions")
    suspend fun reportRecognition(@Body log: RecognitionDto): RecognitionDto

    /** 扫码码数据 → 云端 AI 候选（契约 §3.11，`mode=label`）。 */
    @Multipart
    @POST("api/v1/ai/recognize")
    suspend fun recognizeByCode(
        @Query("mode") mode: String,
        @Part("code") code: RequestBody,
    ): AiRecognizeResponseDto

    /** 拍照 → 云端视觉候选（契约 §3.11，`mode=vision`，本版服务端 501）。 */
    @Multipart
    @POST("api/v1/ai/recognize")
    suspend fun recognizeByPhoto(
        @Query("mode") mode: String,
        @Part image: MultipartBody.Part,
    ): AiRecognizeResponseDto
}

/** 药品批次传输模型，字段与后端 Jackson camelCase 契约一致（契约 §1.1）。 */
@Serializable
data class MedicineDto(
    val id: String,
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val batchNo: String? = null,
    val traceCode: String? = null,
    val photoUrl: String? = null,
    val familyId: String? = null,
    val memberId: String? = null,
    val usageNote: String? = null,
    val source: String? = null,
    val identitySource: String? = null,
    /** 服务端历史数据可能为 null，按「已贴标签」处理。 */
    val needsTag: Boolean? = null,
)

/** 实物板传输模型（契约 §1.2）。 */
@Serializable
data class PackDto(
    val id: String,
    val medicineId: String,
    val packIndex: Int,
    val openedAt: String? = null,
    val status: String? = null,
)

/** 物理标签传输模型（契约 §1.3）：只存 UID 与所属板，不含业务数据。 */
@Serializable
data class TagDto(
    val uid: String,
    val packId: String,
    val writeStatus: String? = null,
    val writtenAt: String? = null,
    val createdAt: String? = null,
)

/** 碰一碰响应（契约 §3.4）。 */
@Serializable
data class ResolveResponseDto(
    val tag: TagDto,
    val pack: PackDto,
    val medicine: MedicineDto,
    val resultStatus: String? = null,
    val packCount: Long = 0L,
)

/** 建档请求中的单块板 + 标签 UID（契约 §3.1 packs[]）。 */
@Serializable
data class PackWriteDto(
    val id: String,
    val packIndex: Int,
    val tagUid: String? = null,
    val writeStatus: String? = null,
)

/** 建档请求体（契约 §3.1）：批次字段 + packs 数组。 */
@Serializable
data class MedicineRequestDto(
    val id: String,
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val batchNo: String? = null,
    val traceCode: String? = null,
    val photoUrl: String? = null,
    val familyId: String? = null,
    val memberId: String? = null,
    val usageNote: String? = null,
    val source: String? = null,
    val identitySource: String? = null,
    val needsTag: Boolean = false,
    val packs: List<PackWriteDto> = emptyList(),
)

/** 单块板 + 其标签（契约 §3.1 响应）。 */
@Serializable
data class PackWithTagDto(
    val pack: PackDto,
    val tag: TagDto? = null,
)

/** 建档 / 详情响应（契约 §3.1、§3.2）。 */
@Serializable
data class MedicineDetailResponseDto(
    val medicine: MedicineDto,
    val packs: List<PackWithTagDto> = emptyList(),
)

/** 识别记录上报（契约 §3.8）。nfcUid/confidence/timestampEpoch 为空时不序列化。 */
@Serializable
data class RecognitionDto(
    val id: String,
    val medicineId: String,
    val packId: String? = null,
    val nfcUid: String? = null,
    val recognitionMode: String = "nfc",
    val confidence: Double? = null,
    val resultStatus: String,
    val deviceId: String,
    val timestampEpoch: Long? = null,
)

/** `/ai/recognize` 响应中的单字段候选（契约 §3.11）：value + confidence。 */
@Serializable
data class AiCandidateFieldDto(
    val value: String? = null,
    val confidence: Double? = null,
)

/** `/ai/recognize` 响应（契约 §3.11）：候选字段集合，必须人工确认后才落库。 */
@Serializable
data class AiRecognizeResponseDto(
    val fields: Map<String, AiCandidateFieldDto> = emptyMap(),
    val source: String? = null,
)

/** 结构化错误（契约 §4）：用于区分「重复批号 / 标签被占用 / 未建档」等分支。 */
@Serializable
data class ApiErrorDto(
    val code: String? = null,
    val message: String? = null,
    val existingMedicineId: String? = null,
)

/** DTO ↔ 领域模型映射：隔离传输层与领域层。 */
fun MedicineDto.toDomain() = Medicine(
    id = id,
    name = name,
    spec = spec,
    producer = producer,
    productionDate = productionDate,
    expiryDate = expiryDate,
    batchNo = batchNo,
    traceCode = traceCode,
    photoUrl = photoUrl,
    familyId = familyId,
    memberId = memberId,
    usageNote = usageNote,
    source = source ?: Medicine.SOURCE_MANUAL,
    identitySource = IdentitySource.fromWire(identitySource),
    needsTag = needsTag ?: false,
)

fun PackDto.toDomain() = MedicinePack(
    id = id,
    medicineId = medicineId,
    packIndex = packIndex,
    openedAt = openedAt,
    status = PackStatus.fromWire(status),
)

fun TagDto.toDomain() = NfcTag(
    uid = uid,
    packId = packId,
    writeStatus = TagWriteStatus.fromWire(writeStatus),
    writtenAt = writtenAt,
    createdAt = createdAt,
)

fun ResolveResponseDto.toDomain() = ResolvedTag(
    tag = tag.toDomain(),
    pack = pack.toDomain(),
    medicine = medicine.toDomain(),
    packCount = packCount.toInt(),
)

fun MedicineDetailResponseDto.toDomain() = MedicineBatch(
    medicine = medicine.toDomain(),
    packs = packs.map { it.pack.toDomain() },
    tags = packs.mapNotNull { it.tag?.toDomain() },
)

/** 领域批次 + 板 + 标签 → 建档请求体（每块板带自己的 tagUid）。 */
fun Medicine.toRequest(packs: List<MedicinePack>, tags: List<NfcTag>): MedicineRequestDto {
    val tagByPackId = tags.associateBy { it.packId }
    return MedicineRequestDto(
        id = id,
        name = name,
        spec = spec,
        producer = producer,
        productionDate = productionDate,
        expiryDate = expiryDate,
        batchNo = batchNo,
        traceCode = traceCode,
        photoUrl = photoUrl,
        familyId = familyId,
        memberId = memberId,
        usageNote = usageNote,
        source = source,
        identitySource = identitySource.wire,
        needsTag = needsTag,
        packs = packs.map { pack ->
            val tag = tagByPackId[pack.id]
            PackWriteDto(
                id = pack.id,
                packIndex = pack.packIndex,
                tagUid = tag?.uid,
                writeStatus = tag?.writeStatus?.wire,
            )
        },
    )
}

/** 云端候选响应 → 领域候选：缺失字段留 null，置信度转 0..1 的 Float 供大字页展示。 */
fun AiRecognizeResponseDto.toCandidate(): MedicineCandidate {
    fun field(key: String): AiCandidateFieldDto? = fields[key]?.takeIf { !it.value.isNullOrBlank() }
    fun confidenceOf(key: String): Float = field(key)?.confidence?.toFloat()?.coerceIn(0f, 1f) ?: 0f
    return MedicineCandidate(
        name = field("name")?.value,
        nameConfidence = confidenceOf("name"),
        spec = field("spec")?.value,
        specConfidence = confidenceOf("spec"),
        producer = field("producer")?.value,
        producerConfidence = confidenceOf("producer"),
        productionDate = field("productionDate")?.value,
        productionDateConfidence = confidenceOf("productionDate"),
        expiryDate = field("expiryDate")?.value,
        expiryDateConfidence = confidenceOf("expiryDate"),
        traceCode = field("traceCode")?.value,
        source = source,
    )
}

/** 领域识别记录 → 上报请求体（契约 §3.8）。 */
fun RecognitionReport.toDto() = RecognitionDto(
    id = id,
    medicineId = medicineId,
    packId = packId,
    nfcUid = nfcUid,
    recognitionMode = recognitionMode.wire,
    confidence = confidence,
    resultStatus = resultStatus.wire,
    deviceId = deviceId,
    timestampEpoch = timestampEpoch,
)
