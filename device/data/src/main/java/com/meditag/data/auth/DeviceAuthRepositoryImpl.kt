package com.meditag.data.auth

import com.meditag.data.remote.MeditagApi
import com.meditag.data.remote.PairDeviceRequestDto
import com.meditag.domain.model.PairedDevice
import com.meditag.domain.repository.DeviceAuthRepository
import com.meditag.domain.repository.DeviceNotBoundException
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject

/** 设备配对实现：换取长期令牌并安全保存；本机是否已配对由令牌存储判定。 */
class DeviceAuthRepositoryImpl @Inject constructor(
    private val api: MeditagApi,
    private val tokenStore: DeviceTokenStore,
) : DeviceAuthRepository {

    override fun isPaired(): Boolean = tokenStore.isPaired()

    override suspend fun pair(code: String, deviceName: String, model: String): PairedDevice {
        return try {
            val res = api.pair(PairDeviceRequestDto(code, deviceName, model))
            tokenStore.save(res.deviceToken, res.deviceId, res.familyId, res.name ?: deviceName)
            PairedDevice(res.deviceId, res.familyId, res.name ?: deviceName)
        } catch (e: HttpException) {
            val message = if (e.code() == 400) {
                "配对码无效或已过期，请让家人重新生成"
            } else {
                "配对失败（${e.code()}），请重试"
            }
            throw DeviceNotBoundException(message, e)
        } catch (e: IOException) {
            throw DeviceNotBoundException("网络异常，请重试", e)
        }
    }

    override fun clear() = tokenStore.clear()
}
