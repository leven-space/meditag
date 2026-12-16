package com.meditag.data.remote

import com.meditag.domain.model.Medicine
import kotlinx.serialization.Serializable
import retrofit2.http.*

/** 联调基址：真机需替换为后台所在局域网 IP；后续改为环境变量/BuildConfig 注入。 */
object ApiConfig {
    const val BASE_URL = "http://192.168.1.100:8080/"
}

/** 与 docs/contracts/api.md 对齐的设备侧 API。全部实时请求，失败即提示重试，无补报队列。 */
interface MeditagApi {

    @GET("api/v1/medicines/{id}")
    suspend fun getMedicine(@Path("id") id: String): MedicineDto

    @POST("api/v1/medicines")
    suspend fun upsertMedicine(@Body medicine: MedicineDto): MedicineDto

    @POST("api/v1/recognitions")
    suspend fun reportRecognition(@Body log: RecognitionDto): RecognitionDto
}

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
    val nfcUid: String? = null,
    val familyId: String? = null,
    val memberId: String? = null,
    val usageNote: String? = null,
    val source: String = "manual",
)

@Serializable
data class RecognitionDto(
    val id: String,
    val medicineId: String,
    val nfcUid: String,
    val resultStatus: String,
    val deviceId: String,
    val timestampEpoch: Long,
)

/** DTO ↔ 领域模型映射：隔离传输层与领域层。 */
fun MedicineDto.toDomain() = Medicine(
    id = id,
    name = name,
    spec = spec,
    producer = producer,
    productionDate = productionDate,
    expiryDate = expiryDate,
    nfcUid = nfcUid,
    familyId = familyId,
    source = source,
)

fun Medicine.toDto() = MedicineDto(
    id = id,
    name = name,
    spec = spec,
    producer = producer,
    productionDate = productionDate,
    expiryDate = expiryDate,
    nfcUid = nfcUid,
    familyId = familyId,
    source = source,
)
