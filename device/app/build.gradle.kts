plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.meditag.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.meditag.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
        ndk {
            // OpenCV 全 ABI 原生库约 120MB；测试机/目标机均为 arm64（红米 Note 14 Pro），只打 arm64-v8a 控制体积。
            abiFilters.add("arm64-v8a")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    androidResources {
        // 预渲染语音（assets/voice/*.m4a）用 AssetFileDescriptor#openFd 直接播放，必须保持未压缩
        noCompress += listOf("m4a")
    }
    packaging {
        jniLibs {
            // OpenCV 与 ML Kit 都可能携带 libc++_shared.so，合并 APK 时任取一份兼容版本，避免重复文件构建失败。
            pickFirsts += "**/libc++_shared.so"
        }
    }
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(project(":presentation"))
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    // 视频引导采集：CameraX 预览 + 录像 + 帧分析（质量提示/自动补光）
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.camera.video)
    implementation(libs.mlkit.text.recognition.chinese)
    implementation(libs.opencv)
    implementation(libs.androidx.exifinterface)
    implementation(libs.okhttp)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
}
