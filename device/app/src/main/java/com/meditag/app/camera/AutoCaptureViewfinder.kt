package com.meditag.app.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.meditag.domain.capture.FrameSampler
import com.meditag.domain.capture.TorchMode
import com.meditag.presentation.EntryViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 视频引导采集（app 层，依赖 CameraX）：
 * - PreviewView 预览 + VideoCapture(Recorder) 录制药盒 360° 引导视频 + ImageAnalysis 约 200ms 抽一帧算亮度/清晰度/稳定度；
 * - 录制节奏由 EntryViewModel 的 onVideoTick 驱动（每 100ms 回调一次）：正面停 3 秒 → 慢转 7 秒 → 背面停 3 秒；
 * - 录制到 `cacheDir/meditag_video_*.mp4`（不录音频），收尾时停止录像并由 [VideoFrameExtractor] 抽出 6 帧交给 ViewModel；
 * - 帧分析只用于实时质量提示与自动补光；旋转阶段由 ViewModel 忽略「晃动」且不语音打断；
 * - 相机常驻预览，但只在录制态跑帧分析/自动补光；离开录制态自动关灯；
 * - 部分机型不支持 预览+录像+帧分析 三路并发时自动降级为 预览+录像（仍可录制，仅少实时提示）。
 *
 * 拍照权限在本组件内请求；录制态被拒或相机不可用回调 ViewModel 退出并语音提示。
 */
@Composable
fun AutoCaptureViewfinder(
    modifier: Modifier = Modifier,
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    showTorchButton: Boolean = true,
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { allowed ->
        granted = allowed
        denied = !allowed
        if (!allowed && viewModel.uiState.value.captureMode) viewModel.onCameraPermissionDenied()
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(Manifest.permission.CAMERA)
    }
    // 非采集态被拒只提示不报错；点「开始录像识别」进入录制态时再请求一次
    LaunchedEffect(state.captureMode) {
        if (state.captureMode && !granted) launcher.launch(Manifest.permission.CAMERA)
    }
    if (!granted) {
        Box(
            modifier = modifier.background(Color(0xFF16181C)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (denied) "相机权限未开启，可用相册导入或手动输入" else "正在请求相机权限…",
                color = Color.White,
                fontSize = 24.sp,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // COMPATIBLE = TextureView：圆角裁剪能生效，避免 SurfaceView 溢出卡片圆角
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var torchMode by remember { mutableStateOf(TorchMode.AUTO) }
    var torchOn by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    val torch = remember {
        CameraTorch { mode, on, flash ->
            torchMode = mode
            torchOn = on
            hasFlash = flash
        }
    }
    val session = remember { CameraSession(context, previewView, torch) }
    DisposableEffect(lifecycleOwner) {
        session.start(lifecycleOwner, viewModel)
        onDispose { session.stop() }
    }
    // 离开录制态自动关灯并复位，避免识别完成后手电筒常亮
    LaunchedEffect(state.captureMode) {
        if (!state.captureMode) torch.reset()
    }
    // 开始/重录：启动录像 → 每 100ms 驱动阶段推进 → 收到收尾请求后停止录像、抽帧并回调 ViewModel
    LaunchedEffect(state.captureMode, state.videoAttempt) {
        if (!state.captureMode) return@LaunchedEffect
        if (!session.awaitReady()) {
            viewModel.onCameraUnavailable()
            return@LaunchedEffect
        }
        if (!session.startRecording(viewModel)) {
            viewModel.onVideoCaptureFailed()
            return@LaunchedEffect
        }
        val startedAt = SystemClock.elapsedRealtime()
        try {
            while (isActive) {
                val current = viewModel.uiState.value
                if (!current.captureMode || current.videoAttempt != state.videoAttempt) break
                if (!current.videoRecording) {
                    val frames = session.stopAndExtractFrames()
                    viewModel.onVideoFramesReady(frames)
                    break
                }
                viewModel.onVideoTick(SystemClock.elapsedRealtime() - startedAt)
                if (!viewModel.uiState.value.videoRecording) continue
                delay(VIDEO_TICK_MS)
            }
        } finally {
            // 取消/重录/页面销毁：确保停止录像并清理临时文件（已收尾时为空操作）
            session.cancelRecording()
        }
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        // 录制态才显示补光灯按钮：非录制态的悬浮卡片/滚动容器在它上层，避免出现点不动的假按钮
        if (showTorchButton) {
            TorchButton(
                mode = torchMode,
                torchOn = torchOn,
                hasFlash = hasFlash,
                onToggle = { torch.setMode(nextTorchMode(torchMode)) },
                // 与录制态顶部 64dp 悬浮栏垂直居中对齐
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = 10.dp),
            )
        }
    }
}

/** CameraX 会话：生命周期绑定 + 录像 + 帧分析 + 自动补光。公开方法只在主线程调用。 */
private class CameraSession(
    private val context: Context,
    private val previewView: PreviewView,
    private val torch: CameraTorch,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val sampler = FrameSampler()

    private var videoCapture: VideoCapture<Recorder>? = null
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var viewModel: EntryViewModel? = null

    private val readyDeferred = CompletableDeferred<Boolean>()
    private var activeRecording: Recording? = null
    private var activeVideoFile: File? = null
    private var finalizeDeferred: CompletableDeferred<Boolean>? = null
    private var stopRequested = false

    /** 每次开始/取消递增，隔离旧录像迟到的 Finalize 回调（避免误报新一段录像失败）。 */
    private var recordingGeneration = 0

    @Volatile
    private var stopped = false

    /** 预览视口宽高比：用于把屏幕上的引导框换算成 FILL_CENTER 裁剪后的真实 ROI。 */
    @Volatile
    private var viewportAspect = 4f / 3f

    private var lastSampleAt = 0L

    fun start(lifecycleOwner: LifecycleOwner, vm: EntryViewModel) {
        viewModel = vm
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                if (stopped) return@addListener
                try {
                    val cameraProvider = future.get()
                    provider = cameraProvider
                    val preview = Preview.Builder()
                        .setResolutionSelector(aspectSelector())
                        .build()
                        .also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    val recorder = Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.fromOrderedList(
                                listOf(Quality.HD, Quality.SD),
                                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
                            ),
                        )
                        .build()
                    val video = VideoCapture.withOutput(recorder)
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(analysisSelector())
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(analysisExecutor, ::analyze) }
                    cameraProvider.unbindAll()
                    val bound = try {
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            video,
                            analysis,
                        )
                    } catch (e: Exception) {
                        // 部分机型不支持 预览+录像+帧分析 三路并发：退回预览+录像，仍可完成录制
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            video,
                        )
                    }
                    videoCapture = video
                    camera = bound
                    torch.attach(bound)
                    previewView.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                        val width = right - left
                        val height = bottom - top
                        if (width > 0 && height > 0) {
                            viewportAspect = width.toFloat() / height
                        }
                    }
                    installTapToFocus()
                    readyDeferred.complete(true)
                } catch (e: Exception) {
                    readyDeferred.complete(false)
                    vm.onCameraUnavailable()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    suspend fun awaitReady(): Boolean =
        withTimeoutOrNull(READY_TIMEOUT_MS) { readyDeferred.await() } ?: false

    /** 点击画面任意位置对焦/测光（CameraX 手动绑定 Preview 时不会自动提供点击对焦）。 */
    private fun installTapToFocus() {
        previewView.setOnTouchListener { view, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                camera?.cameraControl?.startFocusAndMetering(
                    FocusMeteringAction.Builder(
                        point,
                        FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
                    ).setAutoCancelDuration(3, TimeUnit.SECONDS).build(),
                )
                view.performClick()
            }
            true
        }
    }

    /** 录制开始时在引导框中心触发一次 AF/AE，帮助近距离药盒小字尽快清晰。 */
    private fun focusOnGuideFrame() {
        val control = camera?.cameraControl ?: return
        val width = previewView.width.takeIf { it > 0 } ?: return
        val height = previewView.height.takeIf { it > 0 } ?: return
        val factory = SurfaceOrientedMeteringPointFactory(width.toFloat(), height.toFloat())
        val point = factory.createPoint(
            (RoiSpec.LEFT + RoiSpec.RIGHT) / 2f,
            (RoiSpec.TOP + RoiSpec.BOTTOM) / 2f,
        )
        runCatching {
            control.startFocusAndMetering(
                FocusMeteringAction.Builder(
                    point,
                    FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
                ).setAutoCancelDuration(2, TimeUnit.SECONDS).build(),
            )
        }
    }

    /** 开始录制一段无音频视频；返回 false 表示当前无法启动（由 ViewModel 提示重试）。 */
    fun startRecording(vm: EntryViewModel): Boolean {
        cancelRecording()
        val capture = videoCapture ?: return false
        val generation = ++recordingGeneration
        val file = File(context.cacheDir, "meditag_video_${System.currentTimeMillis()}.mp4")
        stopRequested = false
        val pending = CompletableDeferred<Boolean>()
        finalizeDeferred = pending
        activeVideoFile = file
        return try {
            val options = FileOutputOptions.Builder(file).build()
            val recording = capture.output
                .prepareRecording(context, options)
                .start(ContextCompat.getMainExecutor(context)) { event ->
                    if (event is VideoRecordEvent.Finalize) {
                        val ok = !event.hasError() && file.exists() && file.length() > 0
                        pending.complete(ok)
                        if (!ok) {
                            file.delete()
                            if (generation == recordingGeneration && !stopRequested) {
                                mainHandler.post { vm.onVideoCaptureFailed() }
                            }
                        }
                    }
                }
            activeRecording = recording
            sampler.reset()
            focusOnGuideFrame()
            true
        } catch (e: Exception) {
            file.delete()
            activeVideoFile = null
            finalizeDeferred = null
            false
        }
    }

    /** 收尾：停止录像并等待 Finalize，再按视频实际时长抽帧；临时视频无论成败都删除。 */
    suspend fun stopAndExtractFrames(): List<EntryViewModel.CapturedPhoto> {
        val recording = activeRecording
        val file = activeVideoFile
        val pending = finalizeDeferred
        activeRecording = null
        activeVideoFile = null
        finalizeDeferred = null
        stopRequested = true
        if (recording == null || file == null) return emptyList()
        runCatching { recording.stop() }
        return try {
            val finalized = pending?.let { withTimeoutOrNull(FINALIZE_TIMEOUT_MS) { it.await() } } ?: false
            if (!finalized) {
                emptyList()
            } else {
                withContext(Dispatchers.IO) { VideoFrameExtractor.extract(file) }
            }
        } finally {
            file.delete()
        }
    }

    /** 取消录像并清理临时文件（幂等；已收尾后调用为空操作）。 */
    fun cancelRecording() {
        recordingGeneration += 1
        val recording = activeRecording
        activeRecording = null
        stopRequested = true
        runCatching { recording?.stop() }
        activeVideoFile?.delete()
        activeVideoFile = null
        finalizeDeferred = null
    }

    fun stop() {
        stopped = true
        cancelRecording()
        if (!readyDeferred.isCompleted) readyDeferred.complete(false)
        torch.stop()
        viewModel = null
        videoCapture = null
        camera = null
        previewView.setOnTouchListener(null)
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { provider?.unbindAll() }
        provider = null
        analysisExecutor.shutdown()
    }

    /** 分析线程：节流采样端侧质量指标（亮度/清晰度/细节/稳定度）→ 回主线程喂给 ViewModel。 */
    private fun analyze(proxy: ImageProxy) {
        try {
            val vm = viewModel ?: return
            if (stopped) return
            // 非录制态只做预览：不采样/不自动补光，节省电量与算力
            if (!vm.uiState.value.captureMode) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastSampleAt < SAMPLE_INTERVAL_MS) return
            lastSampleAt = now
            val roi = RoiCrop.cropLuma(proxy, viewportAspect) ?: return
            // 视频模式不做 OCR；固定给一个非零文本占比，避免触发 NO_TEXT 提示
            val sample = sampler.sample(roi.luma, roi.width, roi.height, TEXT_COVERAGE_PLACEHOLDER)
            torch.onBrightness(sample.brightness)
            mainHandler.post { vm.onFrameSample(sample) }
        } catch (e: Exception) {
            // 单帧异常不打断预览/录制
        } finally {
            proxy.close()
        }
    }

    private fun aspectSelector(): ResolutionSelector =
        ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()

    private fun analysisSelector(): ResolutionSelector =
        ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
                ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
            )
            .build()

    private companion object {
        /** 端侧质量采样间隔：200ms 一帧，用于实时提示与自动补光。 */
        const val SAMPLE_INTERVAL_MS = 200L

        /** 视频帧分析不做 OCR，固定文本占比避开 NO_TEXT 判定。 */
        const val TEXT_COVERAGE_PLACEHOLDER = 0.1f

        /** 等待相机绑定完成的超时。 */
        const val READY_TIMEOUT_MS = 4_000L

        /** 等待录像 Finalize 回调的超时。 */
        const val FINALIZE_TIMEOUT_MS = 4_000L
    }
}

/** 录制阶段驱动节拍：100ms 刷新倒计时/进度与阶段切换。 */
private const val VIDEO_TICK_MS = 100L
