package com.meditag.domain.model

/**
 * 药盒的六个面：拍摄引导按此顺序依次推进，每面最多一张，拍完即引导下一面。
 * 顺序与语音/界面提示文案由 label 提供，domain 不依赖任何 Android 资源。
 */
enum class MedicineFace(val label: String) {
    FRONT("正面"),
    BACK("背面"),
    LEFT("左侧"),
    RIGHT("右侧"),
    TOP("顶面"),
    BOTTOM("底面"),
    ;

    /** 从 0 开始的面序号，与 [entries] 顺序一致。 */
    val order: Int get() = ordinal

    /** 下一面；已是最后一面时返回 null。 */
    fun next(): MedicineFace? = entries.getOrNull(ordinal + 1)
}
