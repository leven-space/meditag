package com.meditag.domain.capture

/**
 * 自动拍照判定器：对连续帧样本做阈值检查并累计「连续达标」帧数。
 * 任一指标不合格立即清零 streak 并返回具体原因；连续 [CaptureConfig.requiredGoodFrames] 帧达标后返回 Ready。
 * 触发 Ready 后内部计数归零，由调用方在拍照完成/切换面时显式 reset。
 */
class AutoCaptureJudge(private val config: CaptureConfig = CaptureConfig()) {

    private var goodStreak = 0

    fun reset() {
        goodStreak = 0
    }

    fun evaluate(sample: FrameSample): CaptureDecision {
        val issue = issueOf(sample)
        if (issue != null) {
            goodStreak = 0
            return CaptureDecision.Adjusting(issue = issue, goodStreak = 0)
        }
        goodStreak += 1
        if (goodStreak >= config.requiredGoodFrames) {
            goodStreak = 0
            return CaptureDecision.Ready
        }
        return CaptureDecision.Adjusting(issue = null, goodStreak = goodStreak)
    }

    /** 当前帧的首要问题；null 表示各项指标都达标。 */
    fun issueOf(sample: FrameSample): FrameIssue? = when {
        sample.brightness < config.minBrightness -> FrameIssue.TOO_DARK
        sample.brightness > config.maxBrightness -> FrameIssue.TOO_BRIGHT
        sample.stability < config.minStability -> FrameIssue.MOVING
        sample.sharpness < config.minSharpness -> FrameIssue.BLURRY
        sample.detail < config.minDetail -> FrameIssue.TOO_PLAIN
        sample.textCoverage < config.minTextCoverage -> FrameIssue.NO_TEXT
        else -> null
    }
}
