package com.meditag.domain.capture

/** 补光灯工作模式：自动（暗了才开）/ 手动强开 / 手动强关（手动期间不再自动）。 */
enum class TorchMode { AUTO, MANUAL_ON, MANUAL_OFF }

/**
 * 补光灯决策（纯 JVM，可单测）：把帧亮度序列变成「要不要切换手电筒」。
 *
 * 关键取舍：
 * - 自动模式只在**连续多帧过暗**后开灯，阈值与 [CaptureConfig.minBrightness] 对齐再加一点余量；
 * - 自动**只开不关**：补光灯本身会抬高画面亮度，若再按亮度关灯会形成「开→变亮→关→变暗→开」震荡；
 *   要关灯由用户手动切到「手动关」，或取景器退出时关灯；
 * - 手动模式优先，切回 AUTO 时重新允许自动开灯；
 * - 切换带冷却时间，避免 CameraX enableTorch 异步回调与亮度采样互相打架。
 */
class TorchDecision(
    private val darkBelow: Float = 0.22f,
    private val requiredDarkSamples: Int = 3,
    private val cooldownMs: Long = 1_500L,
) {
    var mode: TorchMode = TorchMode.AUTO
        private set
    var torchOn: Boolean = false
        private set

    private var darkStreak = 0
    private var autoActivated = false
    private var lastSwitchAt = Long.MIN_VALUE

    /** [brightness] 为 0..1 的画面平均亮度；返回 true 表示 [torchOn] 变了，调用方需要真正切灯。 */
    fun onBrightness(brightness: Float, nowMs: Long): Boolean {
        if (mode != TorchMode.AUTO || autoActivated || torchOn) return false
        if (!brightness.isFinite() || brightness >= darkBelow) {
            darkStreak = 0
            return false
        }
        darkStreak += 1
        if (darkStreak < requiredDarkSamples) return false
        if (lastSwitchAt != Long.MIN_VALUE && nowMs - lastSwitchAt < cooldownMs) return false
        return switchTo(true, nowMs)
    }

    /** 用户切换模式；返回 true 表示灯状态发生变化。 */
    fun setMode(mode: TorchMode, nowMs: Long): Boolean {
        this.mode = mode
        darkStreak = 0
        autoActivated = false
        val desired = when (mode) {
            TorchMode.AUTO -> torchOn
            TorchMode.MANUAL_ON -> true
            TorchMode.MANUAL_OFF -> false
        }
        return if (desired == torchOn) false else switchTo(desired, nowMs)
    }

    /** 取景器退出：关灯并复位；返回 true 表示确实需要关灯。 */
    fun stop(nowMs: Long): Boolean {
        darkStreak = 0
        autoActivated = false
        mode = TorchMode.AUTO
        return if (torchOn) switchTo(false, nowMs) else false
    }

    private fun switchTo(on: Boolean, nowMs: Long): Boolean {
        torchOn = on
        lastSwitchAt = nowMs
        if (on && mode == TorchMode.AUTO) autoActivated = true
        return true
    }
}
