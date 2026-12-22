package com.meditag.app.camera.unified

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.meditag.app.camera.CameraPermissionPlaceholder
import com.meditag.app.camera.CameraTorch
import com.meditag.app.camera.CameraTorchButton
import com.meditag.app.camera.FullFrameLuma
import com.meditag.app.camera.RealtimeFrameEncoder
import com.meditag.app.camera.RoiCrop
import com.meditag.app.camera.RoiSpec
import com.meditag.app.camera.VideoFrameExtractor
import com.meditag.app.camera.cameraAnalysisSelector
import com.meditag.app.camera.cameraAspectSelector
import com.meditag.app.camera.createPreviewView
import com.meditag.app.camera.rememberCameraPermission
import com.meditag.app.camera.rememberTorchController
import com.meditag.app.camera.scan.BarcodeAnalysisEngine
import com.meditag.app.camera.tracking.SubjectTrackerHub
import com.meditag.data.scan.BarcodeScanner
import com.meditag.domain.capture.FrameSampler
import com.meditag.domain.scan.BarcodeResult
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
 * 统一采集相机（融合后的唯一 CameraX 会话，取代旧 AutoCaptureViewfinder + BarcodeScanViewfinder
 * 两个互斥会话）。
 *
 * 单会话绑定 Preview + VideoCapture(Recorder) + ImageAnalysis（三路不支持时降级 Preview+Video），
 * 分析线程按 [EntryViewModel.UiState] 门控扇出，杜绝两个相机会话抢占资源：
 * - `captureMode=true`（AI 默认）：视频引导录制 + 200ms 质量采样/实时 AI 抓帧（逻辑与旧版一致），
 *   后续在此同帧上追加静默码证据与主体追踪；
 * - `scanMode=true`（次要扫码模式）：整帧灰度交给 [BarcodeAnalysisEngine] 的 INTERACTIVE 节拍
 *   （ZXing 300ms + 中文 OCR 600ms + 商品码 700ms 等待窗），读到码回 VM 暂存待确认；
 * - 两者都否（表单态仅预览）：分析器立即 return，不跑 OCR/质量/追踪/补光，避免资源占用与手电筒常亮。
 *
 * 录制节奏、抽帧、降级、权限请求、点击对焦、补光复位均沿用经过真机验证的旧实现。
 */
@Composable
fun UnifiedCaptureViewfinder(
    modifier: Modifier = Modifier,
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    scanner: BarcodeScanner,
) {
    val context = LocalContext.current
    val permission = rememberCameraPermission {
        if (viewModel.uiState.value.captureMode || viewModel.uiState.value.scanMode) {
            viewModel.onCameraPermissionDenied()
        }
    }
    // 进入采集/扫码态但权限缺失时再请求一次（首次进入表单态已自动请求）。
    LaunchedEffect(state.captureMode, state.scanMode) {
        if ((state.captureMode || state.scanMode) && !permission.granted) permission.request()
    }
    if (!permission.granted) {
        CameraPermissionPlaceholder(
            modifier = modifier,
            text = if (permission.denied) "相机权限未开启，可用相册导入或手动输入" else "正在请求相机权限…",
        )
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { createPreviewView(context) }
    val torchController = rememberTorchController()
    val torch = torchController.torch
    val session = remember { UnifiedCameraSession(context, previewView, torch, scanner) }
    DisposableEffect(lifecycleOwner) {
        session.start(lifecycleOwner, viewModel)
        onDispose { session.stop() }
    }

    // 离开采集与扫码态自动关灯并复位，避免识别/扫码结束后手电筒常亮。
    LaunchedEffect(state.captureMode, state.scanMode) {
        if (!state.captureMode && !state.scanMode) torch.reset()
    }

    // 扫码模式「重新扫」：清空引擎闩/等待窗（scanEpoch 递增），无需重建相机会话。
    LaunchedEffect(state.scanEpoch, state.scanMode) {
        if (state.scanMode) session.resetScanLatch()
    }

    // 仅 AI 采集态运行主体追踪；退出采集立即释放 OpenCV 轨迹并清空动态框。
    LaunchedEffect(state.captureMode) {
        session.setTrackingActive(state.captureMode)
    }

    // 开始/重录：启动录像 → 每 100ms 驱动阶段推进 → 收到收尾请求后停止录像、抽帧并回调 ViewModel。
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
            // 取消/重录/页面销毁：确保停止录像并清理临时文件（已收尾时为空操作）。
            session.cancelRecording()
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        // 采集态或扫码态才显示补光灯按钮；表单态悬浮卡/滚动容器在上层，避免出现点不动的假按钮。
        if (state.captureMode || state.scanMode) CameraTorchButton(torchController)
    }
}

/** 统一 CameraX 会话：生命周期绑定 + 录像 + 帧分析扇出 + 扫码引擎 + 自动补光。公开方法只在主线程调用。 */
private class UnifiedCameraSession(
    private val context: Context,
    private val previewView: PreviewView,
    private val torch: CameraTorch,
    private val scanner: BarcodeScanner,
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

    /** 扫码引擎按需创建（进入扫码态才初始化 ML Kit 中文识别客户端），stop 时释放。 */
    private var barcodeEngine: BarcodeAnalysisEngine? = null

    /** AI 采集态静默读码引擎（SILENT 去重模式），与交互扫码引擎互斥使用、独立创建/释放。 */
    private var silentCodeEngine: BarcodeAnalysisEngine? = null

    /** 整帧灰度缓冲复用（扫码读码 / 静默码证据）。 */
    private var fullLumaBuffer: ByteArray? = null

    /**
     * 静默引擎在主线程回调命中码后置位的「待抓证据帧」请求；下一次分析 tick（≤200ms）在
     * 分析线程用当前 proxy 编码 JPEG 并连同码结果回 VM。跨线程仅用 volatile 字段传递这一帧请求。
     */
    @Volatile
    private var pendingEvidenceResult: BarcodeResult? = null
    @Volatile
    private var evidenceGrabPending = false

    /** 主体追踪编排中枢；在 [start] 拿到 VM 后创建，OpenCV 调用与高频状态均隔离在分析线程。 */
    private var trackingHub: SubjectTrackerHub? = null

    fun start(lifecycleOwner: LifecycleOwner, vm: EntryViewModel) {
        viewModel = vm
        trackingHub = SubjectTrackerHub(vm.trackingController)
        // 防御首帧/重建时 captureMode 已为 true：与后续 LaunchedEffect 幂等（setActive 内部去重）。
        val initiallyCapturing = vm.uiState.value.captureMode
        runCatching { analysisExecutor.execute { trackingHub?.setActive(initiallyCapturing) } }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                if (stopped) return@addListener
                try {
                    val cameraProvider = future.get()
                    provider = cameraProvider
                    val preview = Preview.Builder()
                        .setResolutionSelector(cameraAspectSelector())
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
                        .setResolutionSelector(cameraAnalysisSelector())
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
                        // 部分机型不支持 预览+录像+帧分析 三路并发：退回预览+录像，仍可完成录制。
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

    /** 点击画面：对焦/测光（保留旧行为）+ 把视口归一化点交给追踪点按种子。 */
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
                val w = view.width.takeIf { it > 0 }?.toFloat()
                val h = view.height.takeIf { it > 0 }?.toFloat()
                if (w != null && h != null) {
                    // 点按种子切到分析线程执行，与帧处理串行，避免 OpenCV 状态并发。
                    val vx = (event.x / w).coerceIn(0f, 1f)
                    val vy = (event.y / h).coerceIn(0f, 1f)
                    runCatching { analysisExecutor.execute { trackingHub?.onViewportTap(vx, vy) } }
                }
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
        // meteringPointFactory 与触摸对焦（event.x/y）使用同一 PreviewView 像素坐标空间；
        // RoiSpec 是 0..1 归一化比例，必须先乘宽高，直接传 0.5 会被解释成左上角附近的像素点，
        // 导致近距药盒的 AF/AE 计量错位、小字发虚。
        val point = previewView.meteringPointFactory.createPoint(
            (RoiSpec.LEFT + RoiSpec.RIGHT) / 2f * width,
            (RoiSpec.TOP + RoiSpec.BOTTOM) / 2f * height,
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

    /** 扫码模式「重新扫」：重置交互引擎闩与商品码等待窗。 */
    fun resetScanLatch() {
        barcodeEngine?.resetLatch()
    }

    /** AI 采集态开关：激活/停止主体追踪（post 到分析线程与帧处理串行）。 */
    fun setTrackingActive(active: Boolean) {
        // 会话停止后 executor 已 shutdown，状态抖动抵达时静默丢弃即可。
        runCatching { analysisExecutor.execute { trackingHub?.setActive(active) } }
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
        barcodeEngine?.release()
        barcodeEngine = null
        silentCodeEngine?.release()
        silentCodeEngine = null
        pendingEvidenceResult = null
        evidenceGrabPending = false
        // 在关闭分析线程前释放追踪原生 Mat 并复位高频状态。
        trackingHub?.let { hub -> runCatching { analysisExecutor.execute { hub.setActive(false) } } }
        trackingHub = null
        analysisExecutor.shutdown()
    }

    /** 分析线程：按当前模式扇出（扫码 / AI 采集质量），非活动态直接关闭帧不做任何处理。 */
    private fun analyze(proxy: ImageProxy) {
        try {
            val vm = viewModel ?: return
            if (stopped) return
            val ui = vm.uiState.value
            val inScan = ui.scanMode
            val inCapture = ui.captureMode
            // 表单态仅预览：不采样/不扫码/不自动补光，节省电量与算力。
            if (!inScan && !inCapture) return

            val now = SystemClock.elapsedRealtime()

            if (inScan) {
                analyzeScan(proxy, vm, now)
                return
            }
            analyzeCapture(proxy, vm, now)
        } catch (e: Exception) {
            // 单帧异常不打断预览/录制/扫码。
        } finally {
            proxy.close()
        }
    }

    /** 扫码模式：整帧灰度 + 亮度驱动补光，交给交互式条码/OCR 引擎（内部限频）。 */
    private fun analyzeScan(proxy: ImageProxy, vm: EntryViewModel, now: Long) {
        val frame = FullFrameLuma.read(proxy, fullLumaBuffer) ?: return
        fullLumaBuffer = frame.luma
        torch.onBrightness(frame.averageBrightness())
        val engine = barcodeEngine ?: createEngine(vm).also { barcodeEngine = it }
        engine.onFrame(frame, now)
    }

    private fun createEngine(vm: EntryViewModel): BarcodeAnalysisEngine =
        BarcodeAnalysisEngine(
            scanner = scanner,
            mode = BarcodeAnalysisEngine.Mode.INTERACTIVE,
            mainHandler = mainHandler,
            onResult = { result -> vm.onScanCodeFound(result) },
        )

    /**
     * AI 采集态：200ms 质量采样/实时 AI 抓帧（旧逻辑）+ 同帧扇出静默码引擎（ZXing/OCR 自限频）
     * + 命中码后的证据帧抓取。码是 AI 一体化识别的内置能力，不切换模式、不弹窗。
     */
    private fun analyzeCapture(proxy: ImageProxy, vm: EntryViewModel, now: Long) {
        // 高频主体追踪独立于 200ms 质量采样节拍（Hub 内部按 50ms 节流并自行读取整帧灰度），
        // 必须放在采样节流 return 之前，否则动态框会被降频到 5fps。
        trackingHub?.onAnalysisFrame(proxy, now, viewportAspect)

        if (now - lastSampleAt < SAMPLE_INTERVAL_MS) return
        lastSampleAt = now
        val roi = RoiCrop.cropLuma(proxy, viewportAspect) ?: return
        // 视频模式不做 OCR；固定给一个非零文本占比，避免触发 NO_TEXT 提示。
        val sample = sampler.sample(roi.luma, roi.width, roi.height, TEXT_COVERAGE_PLACEHOLDER)
        torch.onBrightness(sample.brightness)

        // 静默码证据：仅在 ZXing/OCR 节拍到点时做整帧降采样，避免每个 200ms tick 都全帧读取。
        val engine = silentCodeEngine ?: createSilentEngine(vm).also { silentCodeEngine = it }
        if (engine.acceptsFrame(now)) {
            val full = FullFrameLuma.read(proxy, fullLumaBuffer)
            if (full != null) {
                fullLumaBuffer = full.luma
                engine.onFrame(full, now)
            }
        }

        // 静默引擎上一轮（≤200ms 前）命中码：在当前帧抓一张证据 JPEG（画面连续，码仍在盒/板上）。
        val evidenceCode = if (evidenceGrabPending) pendingEvidenceResult else null
        val evidenceJpeg = if (evidenceCode != null) RealtimeFrameEncoder.encodeJpeg(proxy) else null
        if (evidenceCode != null) {
            evidenceGrabPending = false
            pendingEvidenceResult = null
            if (evidenceJpeg != null) {
                mainHandler.post { vm.onCodeEvidenceCaptured(evidenceCode, evidenceJpeg) }
            }
        }

        // 实时引导：引擎门控通过时在分析线程把当前帧编码为转正 JPEG，随样本一起回主线程。
        val grab = vm.shouldGrabRealtimeFrame(sample)
        val jpeg = if (grab) RealtimeFrameEncoder.encodeJpeg(proxy) else null
        mainHandler.post {
            when {
                jpeg != null -> vm.onRealtimeFrameCaptured(jpeg)
                grab -> vm.onRealtimeFrameEncodeFailed()
            }
            vm.onFrameSample(sample)
        }
    }

    private fun createSilentEngine(vm: EntryViewModel): BarcodeAnalysisEngine =
        BarcodeAnalysisEngine(
            scanner = scanner,
            mode = BarcodeAnalysisEngine.Mode.SILENT,
            mainHandler = mainHandler,
            onResult = { result ->
                // 引擎已按文本节流去重；这里只登记最近命中，由下一个分析 tick 抓证据帧。
                pendingEvidenceResult = result
                evidenceGrabPending = true
                // 条码角点同时作为主体追踪的强证据种子（sensor 归一化空间，Hub 下帧消费）。
                trackingHub?.offerBarcode(result.points)
            },
        )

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
