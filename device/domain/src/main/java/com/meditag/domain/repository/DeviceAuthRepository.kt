package com.meditag.domain.repository

import com.meditag.domain.model.PairedDevice

/**
 * 设备身份仓储：设备不登录，凭家庭生成的 6 位配对码换长期令牌。
 * 令牌的存储与请求注入由 data 层实现；领域层只关心「是否已配对」与「配对动作」。
 */
interface DeviceAuthRepository {
    /** 本机是否已持有有效设备令牌。 */
    fun isPaired(): Boolean

    /** 凭配对码绑定家庭；成功后令牌由实现方安全保存。 */
    suspend fun pair(code: String, deviceName: String, model: String): PairedDevice

    /** 清除本机令牌（解绑/换绑家庭时使用）。 */
    fun clear()
}

/** 设备未绑定或令牌已失效：上层应提示「请让家人重新绑定」并进入配对页。 */
class DeviceNotBoundException(
    message: String = "设备未绑定，请让家人给您重新绑定",
    cause: Throwable? = null,
) : RuntimeException(message, cause)
