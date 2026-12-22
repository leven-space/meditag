package com.meditag.domain.model

/**
 * 药盒的采集面。
 *
 * 六个**引导拍摄面** [GUIDED_FACES] 按 正面 → 背面 → 左侧 → 右侧 → 顶面 → 底面 顺序推进，
 * 每面最多一张，拍完即引导下一面；顺序与语音/界面提示文案由 label 提供，domain 不依赖 Android 资源。
 *
 * [CODE] 不属于引导拍摄序列，而是统一相机 AI 态静默读码成功瞬间额外留存的「条码面」证据帧。
 * 枚举上放在末尾以保持六个引导面的 ordinal 与历史照片命名稳定。
 */
enum class MedicineFace(val label: String) {
    FRONT("正面"),
    BACK("背面"),
    LEFT("左侧"),
    RIGHT("右侧"),
    TOP("顶面"),
    BOTTOM("底面"),

    /** 码证据帧（实时读到条码/追溯码时抓帧，随档案关联落盘）；不参与六面引导推进。 */
    CODE("条码面"),
    ;

    /** 从 0 开始的面序号，与 [entries] 顺序一致。 */
    val order: Int get() = ordinal

    /** 是否属于视频引导采集的六个面；[CODE] 证据面为 false。 */
    val isGuidedCaptureFace: Boolean get() = this in GUIDED_FACES

    /** 引导序列中的下一面；已是第六面（或当前面不参与引导，如 [CODE]）时返回 null。 */
    fun next(): MedicineFace? {
        val index = GUIDED_FACES.indexOf(this)
        if (index < 0) return null
        return GUIDED_FACES.getOrNull(index + 1)
    }

    companion object {
        /** 视频引导采集的六个面，顺序固定（不含 [CODE] 证据面）。 */
        val GUIDED_FACES: List<MedicineFace> = listOf(FRONT, BACK, LEFT, RIGHT, TOP, BOTTOM)
    }
}
