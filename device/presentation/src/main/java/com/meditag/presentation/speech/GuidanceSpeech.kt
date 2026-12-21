package com.meditag.presentation.speech

import com.meditag.domain.capture.FrameIssue

/**
 * 视频引导录制的全部播报文案（单一来源）。
 *
 * 固定短句由 `device/scripts/prerender_voice_guidance.py` 预渲染成 `assets/voice` 下的 m4a 音频
 * 并写入 `manifest.json`（文案 → 音频文件映射），app 层 [VoiceGuide] 实现按文案精确匹配播放。
 * 修改任何一句后必须同步更新脚本里的 PHRASES 并重跑脚本，否则该句会退回系统 TTS 播报。
 *
 * 交互节奏（适老化，22 秒）：正面 4 秒准备 + 3 秒停稳 → 慢转 360° 用 9 秒 → 背面 3 秒翻面 + 3 秒停稳。
 */
object GuidanceSpeech {
    const val VIDEO_INTRO = "请把药盒正面朝上，放进框里，拿稳，停 3 秒"
    const val VIDEO_ROTATE = "现在把药盒慢慢向右转一圈，不要着急"
    const val VIDEO_ROTATE_HALFWAY = "继续慢慢转，让每个面都对着镜头"
    const val VIDEO_BACK_HOLD = "请把药盒翻到背面，停 3 秒"
    const val VIDEO_FINISHED = "录好了，正在帮您识别，请稍等"
    const val VIDEO_EMPTY = "视频读取失败，请重新录一次"
    const val CANDIDATE_READY = "信息已经填好，请核对药名和有效期"

    /** 以下两句是动态结果文案，不在预渲染清单里，走系统 TTS 兜底播报。 */
    const val CANDIDATE_PARTIAL = "只查到部分信息，请补填药名"

    const val CANDIDATE_NONE = "没查出药品名称，请重新录制或手动填写"
    const val PERMISSION_DENIED = "需要相机权限才能录制药盒视频，请在系统设置中允许后重试"
    const val CAMERA_UNAVAILABLE = "相机启动失败，请重试或手动填写"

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
     * 需要预渲染的全部固定短句（与脚本 PHRASES 一一对应，共 15 句）。
     * 顺序：视频引导 6 句 + 结果/权限/相机 3 句 + 取景问题 6 句。
     */
    fun prerenderedLines(): List<String> = buildList {
        add(VIDEO_INTRO)
        add(VIDEO_ROTATE)
        add(VIDEO_ROTATE_HALFWAY)
        add(VIDEO_BACK_HOLD)
        add(VIDEO_FINISHED)
        add(VIDEO_EMPTY)
        add(CANDIDATE_READY)
        add(PERMISSION_DENIED)
        add(CAMERA_UNAVAILABLE)
        FrameIssue.entries.forEach { add(issue(it)) }
    }
}
