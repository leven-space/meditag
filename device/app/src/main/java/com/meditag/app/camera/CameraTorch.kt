package com.meditag.app.camera

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.camera.core.Camera
import com.meditag.domain.capture.TorchDecision
import com.meditag.domain.capture.TorchMode

/**
 * CameraX 补光灯控制（app 层）：把 [TorchDecision] 的纯逻辑决策落到 `cameraControl.enableTorch`。
 *
 * - 自动模式：分析帧持续喂亮度，连续暗帧后开灯；开了就不再自动关，避免补光抬亮亮度造成震荡；
 * - 手动模式：用户切换优先，切回 AUTO 才恢复自动；
 * - 无闪光灯机型：`hasFlashUnit()` 为 false，按钮禁用，绝不调用 enableTorch；
 * - 状态变化统一 post 回主线程，供 Compose 叠层显示。
 */
internal class CameraTorch(
    private val onState: (mode: TorchMode, torchOn: Boolean, hasFlash: Boolean) -> Unit,
) {
    private val decision = TorchDecision()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var camera: Camera? = null
    private var hasFlash = false

    fun attach(camera: Camera) {
        this.camera = camera
        hasFlash = runCatching { camera.cameraInfo.hasFlashUnit() }.getOrDefault(false)
        publish()
        if (decision.torchOn) applyTorch()
    }

    /** 分析线程调用：亮度 0..1，来自整帧 Y 平面或取景框 ROI。 */
    fun onBrightness(brightness: Float) {
        if (decision.onBrightness(brightness, SystemClock.elapsedRealtime())) applyTorch()
    }

    /** 主线程调用：用户切换补光灯模式。 */
    fun setMode(mode: TorchMode) {
        val changed = decision.setMode(mode, SystemClock.elapsedRealtime())
        if (changed) applyTorch()
        publish()
    }

    /** 退出采集态：关灯并复位到自动模式，但保留相机绑定（录入页相机常驻预览）。 */
    fun reset() {
        if (decision.stop(SystemClock.elapsedRealtime())) applyTorch()
        publish()
    }

    /** 取景器退出：关灯并解绑相机，防止手电筒在后台常亮。 */
    fun stop() {
        val changed = decision.stop(SystemClock.elapsedRealtime())
        if (changed) applyTorch()
        camera = null
        publish()
    }

    private fun applyTorch() {
        if (!hasFlash) return
        runCatching { camera?.cameraControl?.enableTorch(decision.torchOn) }
        publish()
    }

    private fun publish() {
        val mode = decision.mode
        val on = decision.torchOn
        val flash = hasFlash
        mainHandler.post { onState(mode, on, flash) }
    }
}
