package com.meditag.domain.usecase

import com.meditag.domain.model.PairedDevice
import com.meditag.domain.repository.DeviceAuthRepository
import com.meditag.domain.repository.DeviceNotBoundException

/**
 * 设备配对用例（纯 JVM，可单测）：校验 6 位配对码后交给仓储换取长期令牌。
 * 老人只输入一次数字，之后全程免登录。
 */
class PairDevice(
    private val repository: DeviceAuthRepository,
) {
    suspend operator fun invoke(
        code: String,
        deviceName: String,
        model: String,
    ): PairedDevice {
        val normalized = code.trim()
        if (!normalized.matches(Regex("\\d{6}"))) {
            throw DeviceNotBoundException("请输入家人给您的 6 位数字")
        }
        val name = deviceName.trim().ifEmpty { "安心药盒" }
        return repository.pair(normalized, name, model.trim())
    }
}
