package com.meditag.app

import android.app.Application
import com.meditag.app.camera.tracking.OpenCvRuntime
import dagger.hilt.android.HiltAndroidApp

/** Hilt 注入入口；注入链：Application → Activity → ViewModel → Repository → Retrofit。 */
@HiltAndroidApp
class MeditagApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // OpenCV 仅用于端侧主体追踪（LK 光流 + RANSAC）；初始化失败时追踪功能自行降级为静态引导框，不影响主流程。
        OpenCvRuntime.init()
    }
}
