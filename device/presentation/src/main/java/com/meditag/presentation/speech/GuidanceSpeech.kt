package com.meditag.presentation.speech

import com.meditag.domain.capture.FrameIssue
import com.meditag.domain.model.MedicineFace

/**
 * 取景引导的全部播报文案（单一来源）。
 *
 * 固定短句由 `device/scripts/prerender_voice_guidance.py` 预渲染成 `assets/voice` 下的 m4a 音频
 * 并写入 `manifest.json`（文案 → 音频文件映射），app 层 [VoiceGuide] 实现按文案精确匹配播放。
 * 修改任何一句后必须同步更新脚本里的 PHRASES 并重跑脚本，否则该句会退回系统 TTS 播报。
 */
object GuidanceSpeech {
    const val FRONT_INTRO = "请把药盒的正面放进框里，拿稳一点，会自动拍照"
    const val PHOTO_EMPTY = "照片读取失败，请重拍这一面"
    const val FINISHED_ALL = "6 面都拍好了，正在帮您识别，请稍等"
    const val FINISHED_PARTIAL = "照片拍好了，正在帮您识别，请稍等"
    const val CANDIDATE_READY = "信息已经填好，请核对药名和有效期"
    const val PERMISSION_DENIED = "需要相机权限才能自动拍照，请在系统设置中允许后重试"
    const val CAMERA_UNAVAILABLE = "相机启动失败，请重试或手动填写"

    /** 进入某一面时的提示（不含「第 N 面拍好了」的承接句）。 */
    fun promptFor(face: MedicineFace): String = "请把药盒的${face.label}放进框里，会自动拍照"

    /** 拍好第 count 面后，引导翻到 next 面的承接句。 */
    fun capturedTo(count: Int, next: MedicineFace): String =
        "第 $count 面拍好了，请翻到${next.label}，放进框里"

    /** 与已拍的第 matches 面过像时的拦截提示。 */
    fun duplicate(matches: MedicineFace): String =
        "这一面和刚才拍的第 ${matches.order + 1} 面很像，可能已经拍过了，" +
            "请翻到下一面；如果确实是另一面，请点『仍然拍这一面』"

    /** 取景不达标时的纠正提示（同时用于取景框下方字幕与语音）。 */
    fun issue(issue: FrameIssue): String = when (issue) {
        FrameIssue.TOO_DARK -> "这里有点暗，请移到亮一点的地方"
        FrameIssue.TOO_BRIGHT -> "反光太强，请避开强光"
        FrameIssue.MOVING -> "请拿稳手机，不要晃动"
        FrameIssue.BLURRY -> "画面有点糊，请拿稳或靠近一点"
        FrameIssue.TOO_PLAIN -> "框里太空白，请把药盒放进框里"
        FrameIssue.NO_TEXT -> "请把药盒有字的一面朝上，放进框里"
    }

    /**
     * 需要预渲染的全部固定短句（与脚本 PHRASES 一一对应，共 29 句）。
     * 顺序：固定提示 7 → 各面起句 6 → 拍好承接句 5 → 取景问题 6 → 重复拦截 5。
     */
    fun prerenderedLines(): List<String> = buildList {
        add(FRONT_INTRO)
        add(PHOTO_EMPTY)
        add(FINISHED_ALL)
        add(FINISHED_PARTIAL)
        add(CANDIDATE_READY)
        add(PERMISSION_DENIED)
        add(CAMERA_UNAVAILABLE)
        MedicineFace.entries.forEach { add(promptFor(it)) }
        NEXT_FACE_SEQUENCE.forEachIndexed { index, face -> add(capturedTo(index + 1, face)) }
        FrameIssue.entries.forEach { add(issue(it)) }
        DUPLICATE_MATCH_SEQUENCE.forEach { add(duplicate(it)) }
    }

    /** 会作为「下一面」被引导的面（正面后面是背面…底面是最后一面）。 */
    val NEXT_FACE_SEQUENCE: List<MedicineFace> = listOf(
        MedicineFace.BACK,
        MedicineFace.LEFT,
        MedicineFace.RIGHT,
        MedicineFace.TOP,
        MedicineFace.BOTTOM,
    )

    /** 可能被重复检测命中的已拍面（第 1–5 面；第 6 面之后没有下一面）。 */
    val DUPLICATE_MATCH_SEQUENCE: List<MedicineFace> = listOf(
        MedicineFace.FRONT,
        MedicineFace.BACK,
        MedicineFace.LEFT,
        MedicineFace.RIGHT,
        MedicineFace.TOP,
    )
}
