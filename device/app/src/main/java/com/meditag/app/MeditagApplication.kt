package com.meditag.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** Hilt 注入入口；注入链：Application → Activity → ViewModel → Repository → Retrofit。 */
@HiltAndroidApp
class MeditagApplication : Application()
