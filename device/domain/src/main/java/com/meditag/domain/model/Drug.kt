package com.meditag.domain.model

/** 药组：同药名 + 同规格 + 同厂家归为一组；一药多板/多盒共享同一药组。 */
data class Drug(
    val id: String,
    val name: String,
    val spec: String? = null,
    val producer: String? = null,
)

/**
 * 药组匹配规则（纯逻辑，可单测）：
 * 药名、规格、厂家规范化后（去首尾空白、合并连续空白、忽略大小写）都相同即视为同一药组。
 */
object DrugMatcher {

    private val WHITESPACE = Regex("\\s+")

    fun normalize(value: String?): String? =
        value?.trim()?.replace(WHITESPACE, " ")?.ifEmpty { null }

    fun sameGroup(drug: Drug, name: String, spec: String?, producer: String?): Boolean {
        val safeName = normalize(name) ?: return false
        return normalize(drug.name).orEmpty().equals(safeName, ignoreCase = true) &&
            normalize(drug.spec).equals(normalize(spec), ignoreCase = true) &&
            normalize(drug.producer).equals(normalize(producer), ignoreCase = true)
    }

    fun sameGroup(drug: Drug, other: Drug): Boolean =
        sameGroup(drug, other.name, other.spec, other.producer)
}
