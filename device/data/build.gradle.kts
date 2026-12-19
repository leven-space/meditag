plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

/**
 * 联调参数不写进仓库：优先读本地 gradle 属性（`~/.gradle/gradle.properties` 或 -P 传参），
 * 其次读环境变量；两者都没有时用局域网默认地址、Token 留空（内网联调不鉴权）。
 */
val meditagApiBaseUrl: String =
    (providers.gradleProperty("meditag.apiBaseUrl").orNull ?: System.getenv("MEDITAG_API_BASE_URL"))
        ?.takeIf { it.isNotBlank() }
        ?: "http://192.168.1.100:8080/"

val meditagApiToken: String =
    (providers.gradleProperty("meditag.apiToken").orNull ?: System.getenv("MEDITAG_API_TOKEN"))
        ?.trim()
        .orEmpty()

android {
    namespace = "com.meditag.data"
    compileSdk = 34

    defaultConfig {
        minSdk = 26
        buildConfigField("String", "API_BASE_URL", "\"$meditagApiBaseUrl\"")
        buildConfigField("String", "API_TOKEN", "\"$meditagApiToken\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":domain"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
}
