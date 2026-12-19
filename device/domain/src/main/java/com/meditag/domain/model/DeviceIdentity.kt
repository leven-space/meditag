package com.meditag.domain.model

/**
 * 设备标识（契约 §3.8 上报字段 `deviceId`）：由 app 层按机型派生，domain 只承载值，不依赖 Android。
 */
data class DeviceIdentity(val value: String)
