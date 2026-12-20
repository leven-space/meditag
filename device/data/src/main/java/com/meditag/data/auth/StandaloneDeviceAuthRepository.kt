package com.meditag.data.auth

import com.meditag.domain.model.PairedDevice
import com.meditag.domain.repository.DeviceAuthRepository
import com.meditag.domain.repository.DeviceNotBoundException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 单机模式设备身份：不需要配对与设备令牌，本机视为始终「已就绪」。
 * 保留接口实现是为了让原配对相关类继续编译；导航层已不再进入配对页。
 */
@Singleton
class StandaloneDeviceAuthRepository @Inject constructor() : DeviceAuthRepository {
    override fun isPaired(): Boolean = true

    override suspend fun pair(code: String, deviceName: String, model: String): PairedDevice =
        throw DeviceNotBoundException("单机模式不需要配对")

    override fun clear() = Unit
}
