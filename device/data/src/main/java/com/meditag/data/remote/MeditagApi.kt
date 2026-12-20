package com.meditag.data.remote

import com.meditag.domain.model.Medicine
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

/** 联调基址：真机需替换为后台所在局域网 IP；后续改为环境变量/BuildConfig 注入。 */
object ApiConfig {
    /** 出厂默认后台地址；运行期可在配对页「服务器设置」中修改，无需重新打包。 */
    const val DEFAULT_BASE_URL = "http://192.168.31.79:8080"

    /** Retrofit 只做路径拼接，真实 host 由 BaseUrlInterceptor 在运行时替换。 */
    const val RETROFIT_PLACEHOLDER = "http://localhost/"
}

/**
 * 与 docs/contracts/api.md（v3.5 三层模型）对齐的设备侧 API。
 * 标签只写自身 UID，碰一碰走 resolve 实时反查；失败即提示重试，无补报队列。
 */
interface MeditagApi {

    @GET("api/v1/resolve")
    suspend fun resolve(@Query("uid") uid: String): ResolveDto

    @POST("api/v1/medicines")
    suspend fun register(@Body request: RegisterMedicineRequestDto): MedicineDetailDto

    @POST("api/v1/tags/bind")
    suspend fun bindTag(@Body request: TagBindDto): NfcTagDto

    /** 识别日志上报：失败不影响用户看到识别结果，仅用于后台统计与追溯。 */
    @POST("api/v1/recognitions")
    suspend fun reportRecognition(@Body request: RecognitionReportDto): RecognitionReportResponseDto

    /** 设备配对：凭 6 位配对码换长期令牌（匿名接口，仅此一次明文返回）。 */
    @POST("api/v1/devices/pair")
    suspend fun pair(@Body request: PairDeviceRequestDto): PairDeviceResponseDto

    /** 云端 AI 识别：多张药盒照片 multipart 上传，返回候选字段（须人工确认）。 */
    @Multipart
    @POST("api/v1/ai/recognize")
    suspend fun recognize(
        @Part images: List<MultipartBody.Part>,
        @Part("code") code: RequestBody?,
    ): AiRecognitionDto
}

/** AI 识别候选响应：字段 → 值+置信度；source 恒为 ai_candidate，绝不自动落库。 */
@Serializable
data class AiRecognitionDto(
    val fields: Map<String, AiFieldDto> = emptyMap(),
    val source: String = "ai_candidate",
    val mode: String? = null,
    val model: String? = null,
    val promptVersion: String? = null,
    val imageCount: Int = 0,
)

@Serializable
data class AiFieldDto(
    val value: String? = null,
    val confidence: Double? = null,
)

/** 药品传输模型：字段名与后端 Jackson camelCase 契约一致。 */
@Serializable
data class MedicineDto(
    val id: String,
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val traceCode: String? = null,
    val photoUrl: String? = null,
    val familyId: String? = null,
    val memberId: String? = null,
    val usageNote: String? = null,
    val source: String = "manual",
)

/** 碰一碰核心响应：uid → pack → medicine + 服务端过期判断。 */
@Serializable
data class ResolveDto(
    val uid: String,
    val medicine: MedicineDto,
    val resultStatus: String? = null,
    val pack: PackDto? = null,
)

/** 建档响应：批次 + 全部实物板（各带标签）。 */
@Serializable
data class MedicineDetailDto(
    val medicine: MedicineDto,
    val packs: List<PackWithTagDto> = emptyList(),
)

/** 建档请求：1 批次 + N 板一次事务（MVP 设备端每次建 1 板）。 */
@Serializable
data class RegisterMedicineRequestDto(
    val medicine: MedicineDto,
    val packs: List<PackDto>,
)

/** 实物板：packIndex 从 1 起，同一药品内唯一。 */
@Serializable
data class PackDto(
    val id: String,
    val packIndex: Int,
    val tag: NfcTagDto? = null,
)

/** 实物板 + 其标签（未贴标签时 tag 为 null）。 */
@Serializable
data class PackWithTagDto(
    val id: String,
    val packIndex: Int,
    val medicineId: String? = null,
    val tag: NfcTagDto? = null,
)

/** 物理标签：uid 为写入标签内的唯一内容。 */
@Serializable
data class NfcTagDto(
    val uid: String,
    val packId: String? = null,
    val writeStatus: String? = null,
    val writtenAt: String? = null,
)

/** 标签绑定请求：uid → packId。 */
@Serializable
data class TagBindDto(
    val uid: String,
    val packId: String,
    val writeStatus: String = "ok",
    val writtenAt: String? = null,
)

/** 设备配对请求：6 位配对码 + 设备信息。 */
@Serializable
data class PairDeviceRequestDto(
    val code: String,
    val name: String? = null,
    val model: String? = null,
)

/** 设备配对响应：deviceToken 仅此一次明文返回，需安全存储。 */
@Serializable
data class PairDeviceResponseDto(
    val deviceId: String,
    val deviceToken: String,
    val familyId: String,
    val name: String? = null,
)

/** 识别日志上报：familyId/deviceId 由服务端按令牌注入，设备不传。 */
@Serializable
data class RecognitionReportDto(
    val id: String,
    val medicineId: String,
    val packId: String? = null,
    val nfcUid: String? = null,
    val recognitionMode: String = "nfc",
    val resultStatus: String,
    val timestampEpoch: Long,
)

@Serializable
data class RecognitionReportResponseDto(val id: String)

/** DTO ↔ 领域模型映射：隔离传输层与领域层。 */
fun MedicineDto.toDomain() = Medicine(
    id = id,
    name = name,
    spec = spec,
    producer = producer,
    productionDate = productionDate,
    expiryDate = expiryDate,
    familyId = familyId,
    source = source,
    traceCode = traceCode,
)

fun Medicine.toDto() = MedicineDto(
    id = id,
    name = name,
    spec = spec,
    producer = producer,
    productionDate = productionDate,
    expiryDate = expiryDate,
    traceCode = traceCode,
    familyId = familyId,
    source = source,
)
