package com.meditag.app.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.meditag.domain.capture.FrameSampler
import com.meditag.presentation.EntryViewModel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 实时取景自动拍照（app 层，依赖 CameraX + ML Kit）：
 * - PreviewView 预览 + ImageAnalysis 每约 200ms 抽一帧，在取景框 ROI 上算亮度/清晰度/细节/稳定度；
 * - ML Kit 中文 OCR 约每 300ms 跑一次（仅裁剪后的 ROI 灰度位图），文本块面积占比作为「框里是有字的药盒面」信号；
 * - 端侧指标交给 EntryViewModel（domain 的 AutoCaptureJudge 判定）；判定 OK 时 ViewModel 发出 captureRequest，
 *   本组件监听请求用 ImageCapture 拍一张高质量 JPEG，转正/压缩/算 dHash 指纹后回传。
 *
 * 拍照权限在本组件内请求；被拒或相机不可用回调 ViewModel 退出采集并语音提示。
 */
@Composable
fun AutoCaptureViewfinder(
    modifier: Modifier = Modifier,
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { allowed ->
        granted = allowed
        if (!allowed) viewModel.onCameraPermissionDenied()
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(Manifest.permission.CAMERA)
    }
    if (!granted) {
        Box(
            modifier = modifier.background(Color(0xFF16181C)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "正在请求相机权限…",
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
    val session = remember { CameraSession(context, previewView) }
    DisposableEffect(lifecycleOwner) {
        session.start(lifecycleOwner, viewModel)
        onDispose { session.stop() }
    }
    // 换面/取消重复后清空上一面的 OCR 覆盖率与稳定度历史，避免旧面信号误触发自动拍照
    LaunchedEffect(state.currentFace) { session.onFaceChanged() }
    val request = state.captureRequest
    LaunchedEffect(request?.id) {
        if (request != null) session.takePhoto(request, viewModel)
    }
    AndroidView(factory = { previewView }, modifier = modifier)
}

/** CameraX 会话：生命周期绑定 + 帧分析 + OCR + 拍照。只在主线程调用其公开方法。 */
private class CameraSession(
    private val context: Context,
    private val previewView: PreviewView,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val sampler = FrameSampler()
    private val recognizer: TextRecognizer =
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    private val ocrInFlight = AtomicBoolean(false)

    private var imageCapture: ImageCapture? = null
    private var provider: ProcessCameraProvider? = null
    private var viewModel: EntryViewModel? = null

    @Volatile
    private var latestTextCoverage = 0f

    @Volatile
    private var ocrEpoch = 0

    @Volatile
    private var stopped = false

    private var lastSampleAt = 0L
    private var lastOcrAt = 0L

    /** 换面稳定期截止时间：期间只刷新 OCR，不喂判定样本，避免上一面的旧覆盖率/空白 OCR 误报。 */
    @Volatile
    private var judgeAfter = 0L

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
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setResolutionSelector(aspectSelector())
                        .build()
                    imageCapture = capture
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(analysisSelector())
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(analysisExecutor, ::analyze) }
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        capture,
                        analysis,
                    )
                } catch (e: Exception) {
                    vm.onCameraUnavailable()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    /** 切换面后重置 OCR 覆盖率和帧间稳定度历史，并留出 OCR 重新出结果的稳定期。 */
    fun onFaceChanged() {
        ocrEpoch += 1
        latestTextCoverage = 0f
        sampler.reset()
        judgeAfter = SystemClock.elapsedRealtime() + FACE_SETTLE_MS
    }

    fun takePhoto(request: EntryViewModel.CaptureRequest, vm: EntryViewModel) {
        val capture = imageCapture
        if (capture == null) {
            vm.onPhotoCaptured(request.id, ByteArray(0), 0L)
            return
        }
        capture.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
        capture.takePicture(
            analysisExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val photo = try {
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
                        PhotoProcessor.process(bytes, image.imageInfo.rotationDegrees)
                    } catch (e: Exception) {
                        null
                    } finally {
                        image.close()
                    }
                    mainHandler.post {
                        vm.onPhotoCaptured(
                            requestId = request.id,
                            bytes = photo?.jpeg ?: ByteArray(0),
                            fingerprint = photo?.fingerprint ?: 0L,
                        )
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    mainHandler.post { vm.onPhotoCaptured(request.id, ByteArray(0), 0L) }
                }
            },
        )
    }

    fun stop() {
        stopped = true
        viewModel = null
        imageCapture = null
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { provider?.unbindAll() }
        provider = null
        runCatching { recognizer.close() }
        analysisExecutor.shutdown()
    }

    /** 分析线程：裁 ROI → 节流 OCR → 节流采样端侧指标 → 回主线程喂给 ViewModel。 */
    private fun analyze(proxy: ImageProxy) {
        try {
            val vm = viewModel ?: return
            if (stopped) return
            val now = SystemClock.elapsedRealtime()
            val roi = RoiCrop.cropLuma(proxy) ?: return

            // OCR 节奏独立：换面稳定期也继续刷新文字覆盖率
            if (now - lastOcrAt >= OCR_INTERVAL_MS && ocrInFlight.compareAndSet(false, true)) {
                lastOcrAt = now
                runOcr(roi)
            }
            if (now < judgeAfter) return
            if (now - lastSampleAt < SAMPLE_INTERVAL_MS) return
            lastSampleAt = now

            val sample = sampler.sample(roi.luma, roi.width, roi.height, latestTextCoverage)
            mainHandler.post { vm.onFrameSample(sample) }
        } catch (e: Exception) {
            // 单帧异常不打断取景
        } finally {
            proxy.close()
        }
    }

    /** 对 ROI 灰度位图跑中文 OCR，把文字块面积占比写回 latestTextCoverage（异步完成）。 */
    private fun runOcr(roi: LumaRoi) {
        val epoch = ocrEpoch
        val bitmap = bitmapFromLuma(roi)
        val totalArea = (roi.width * roi.height).coerceAtLeast(1).toFloat()
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                if (epoch != ocrEpoch) return@addOnSuccessListener
                var area = 0L
                for (block in result.textBlocks) {
                    if (block.text.isBlank()) continue
                    val box = block.boundingBox ?: continue
                    area += box.width().coerceAtLeast(0).toLong() *
                        box.height().coerceAtLeast(0).toLong()
                }
                latestTextCoverage = (area / totalArea).coerceIn(0f, 1f)
            }
            .addOnFailureListener {
                if (epoch == ocrEpoch) latestTextCoverage = 0f
            }
            .addOnCompleteListener {
                bitmap.recycle()
                ocrInFlight.set(false)
            }
    }

    private fun bitmapFromLuma(roi: LumaRoi): Bitmap {
        val pixels = IntArray(roi.width * roi.height)
        for (index in pixels.indices) {
            val y = roi.luma[index].toInt() and 0xFF
            pixels[index] = (0xFF shl 24) or (y shl 16) or (y shl 8) or y
        }
        return Bitmap.createBitmap(pixels, roi.width, roi.height, Bitmap.Config.ARGB_8888)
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
        /** 端侧指标采样间隔：200ms 一帧 + 连续 3 帧达标 ≈ 0.6s 稳定后自动拍。 */
        const val SAMPLE_INTERVAL_MS = 200L

        /** OCR 间隔：太频繁占 CPU，太慢覆盖率滞后；300ms 兼顾两者。 */
        const val OCR_INTERVAL_MS = 300L

        /** 换面稳定期：等 OCR 在新画面上重新出结果（约 2 次 OCR）再开始判定。 */
        const val FACE_SETTLE_MS = 650L
    }
}
