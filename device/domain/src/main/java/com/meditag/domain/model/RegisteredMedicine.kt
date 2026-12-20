package com.meditag.domain.model

/** 建档结果：药品批次 + 首块实物板 id（写入标签后绑定用，v3.5 三层模型）。 */
data class RegisteredMedicine(
    val medicine: Medicine,
    val packId: String,
)
