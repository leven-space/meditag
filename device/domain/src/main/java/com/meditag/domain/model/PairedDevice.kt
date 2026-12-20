package com.meditag.domain.model

/** 配对成功后的设备身份（令牌由数据层安全存储，不进入领域层）。 */
data class PairedDevice(
    val deviceId: String,
    val familyId: String,
    val name: String,
)
