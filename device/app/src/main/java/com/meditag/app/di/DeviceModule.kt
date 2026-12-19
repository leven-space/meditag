package com.meditag.app.di

import android.os.Build
import com.meditag.domain.model.DeviceIdentity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 设备标识（契约 §3.8 `deviceId`）：只按机型派生，不采集 IMEI/序列号等敏感标识。 */
@Module
@InstallIn(SingletonComponent::class)
object DeviceModule {

    @Provides
    @Singleton
    fun provideDeviceIdentity(): DeviceIdentity {
        val model = Build.MODEL.orEmpty()
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return DeviceIdentity(model.ifEmpty { "meditag-device" })
    }
}
