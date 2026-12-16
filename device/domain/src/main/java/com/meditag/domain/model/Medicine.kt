package com.meditag.domain.model

/** 药品领域模型。纯 Kotlin，不依赖 Android 框架。 */
data class Medicine(
    val id: String,
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val nfcUid: String? = null,
    val familyId: String? = null,
    val source: String = "manual",
)

enum class ExpiryStatus { VALID, EXPIRING, EXPIRED, UNKNOWN }
