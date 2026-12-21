package com.meditag.domain.model

/** 药品有效期状态（统一口径：过期 / 临期 / 有效 / 日期不明）。 */
enum class ExpiryStatus { VALID, EXPIRING, EXPIRED, UNKNOWN }
