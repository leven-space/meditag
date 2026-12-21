package com.meditag.app.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.meditag.data.scan.BarcodeScanner
import com.meditag.domain.capture.TorchMode
import com.meditag.domain.scan.BarcodeKind
import com.meditag.domain.scan.BarcodeResult
import com.meditag.domain.scan.TraceCodeDetector
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 拍照扫码取景器（app 层，CameraX + ZXing + ML Kit 中文 OCR）：
 * - 每 ~300ms 取一帧整画面 Y 平面灰度交给 ZXing 解码（一维码 / 二维码 / DataMatrix / GS1）；
 * - 每 ~600ms 对同一帧跑中文 OCR，从印在盒面的 20 位数字或 GS1 串里找**药品追溯码**；
 * - 追溯码优先于普通商品条码；读到即回调 [onCodeFound] 并停止分析；
 * - 补光灯：默认自动，连续暗帧后自动打开；画面上可手动切换开/关/自动。
 *
 * 本组件只负责预览与补光灯按钮；引导框/提示/结果卡由 presentation 的扫码面板悬浮绘制。
 * 不落盘、不联网、不经过后台；码文本交给录入页的扫码识别链路做 AI 归纳。
 */
@Composable
fun BarcodeScanViewfinder(
    scanner: BarcodeScanner,
    onCodeFound: (BarcodeResult) -> Unit,
    onUnavailable: () -> Unit,
    modifier: Modifier = Modifier,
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
        if (!allowed) onUnavailable()
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }
    if (!granted) {
        Box(modifier.background(Color(0xFF16181C)), contentAlignment = Alignment.Center) {
            Text("正在请求相机权限…", color = Color.White, fontSize = 24.sp)
        }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // COMPATIBLE = TextureView：外层圆角裁剪能生效，避免 SurfaceView 溢出圆角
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
    val session = remember {
        BarcodeCameraSession(context, previewView, scanner, torch, onCodeFound, onUnavailable)
    }
    DisposableEffect(lifecycleOwner) {
        session.start(lifecycleOwner)
        onDispose { session.stop() }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        TorchButton(
            mode = torchMode,
            torchOn = torchOn,
            hasFlash = hasFlash,
            onToggle = { torch.setMode(nextTorchMode(torchMode)) },
            // 与扫码面板顶部 64dp 悬浮栏垂直居中对齐
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = 10.dp),
        )
    }
}

/** 扫码相机会话：只在主线程调用公开方法，帧/OCR 在分析线程。 */
private class BarcodeCameraSession(
    private val context: Context,
    private val previewView: PreviewView,
    private val scanner: BarcodeScanner,
    private val torch: CameraTorch,
    private val onCodeFound: (BarcodeResult) -> Unit,
    private val onUnavailable: () -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val recognizer: TextRecognizer =
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    private val found = AtomicBoolean(false)
    private val ocrInFlight = AtomicBoolean(false)

    @Volatile private var provider: ProcessCameraProvider? = null
    @Volatile private var stopped = false
    @Volatile private var pendingProduct: BarcodeResult? = null
    @Volatile private var pendingAt = 0L
    private var lastDecodeAt = 0L
    private var lastOcrAt = 0L

    fun start(lifecycleOwner: androidx.lifecycle.LifecycleOwner) {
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
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(analysisSelector())
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(executor, ::analyze) }
                    cameraProvider.unbindAll()
                    val camera = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                    torch.attach(camera)
                } catch (e: Exception) {
                    mainHandler.post(onUnavailable)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun analyze(proxy: ImageProxy) {
        try {
            if (stopped || found.get()) return
            val frame = FullFrameLuma.read(proxy) ?: return
            val now = SystemClock.elapsedRealtime()
            torch.onBrightness(frame.averageBrightness())

            if (now - lastDecodeAt >= DECODE_INTERVAL_MS) {
                lastDecodeAt = now
                val result = scanner.decodeLuma(frame.luma, frame.width, frame.height)
                if (result != null) {
                    if (result.kind == BarcodeKind.TRACE_CODE) {
                        emit(result)
                        return
                    }
                    // 普通商品条码先记下，给 OCR 一点时间找印在旁边的 20 位追溯码
                    if (pendingProduct == null) {
                        pendingProduct = result
                        pendingAt = now
                    }
                }
            }
            if (now - lastOcrAt >= OCR_INTERVAL_MS && ocrInFlight.compareAndSet(false, true)) {
                lastOcrAt = now
                runOcr(frame)
            }
            val pending = pendingProduct
            if (pending != null && now - pendingAt >= PRODUCT_HOLD_MS && found.compareAndSet(false, true)) {
                mainHandler.post { onCodeFound(pending) }
            }
        } catch (e: Exception) {
            // 单帧异常不打断扫码
        } finally {
            proxy.close()
        }
    }

    /** OCR 找印在盒面的 20 位追溯码 / GS1 串，命中即优先返回。 */
    private fun runOcr(frame: LumaRoi) {
        val bitmap = bitmapFromLuma(frame)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                val code = TraceCodeDetector.findInText(result.text)
                if (code != null && found.compareAndSet(false, true)) {
                    mainHandler.post { onCodeFound(BarcodeResult(code, "OCR_TRACE", BarcodeKind.TRACE_CODE)) }
                }
            }
            .addOnFailureListener { }
            .addOnCompleteListener {
                bitmap.recycle()
                ocrInFlight.set(false)
            }
    }

    private fun emit(result: BarcodeResult) {
        if (found.compareAndSet(false, true)) mainHandler.post { onCodeFound(result) }
    }

    private fun bitmapFromLuma(roi: LumaRoi): Bitmap {
        val pixels = IntArray(roi.width * roi.height)
        for (index in pixels.indices) {
            val y = roi.luma[index].toInt() and 0xFF
            pixels[index] = (0xFF shl 24) or (y shl 16) or (y shl 8) or y
        }
        return Bitmap.createBitmap(pixels, roi.width, roi.height, Bitmap.Config.ARGB_8888)
    }

    fun stop() {
        stopped = true
        found.set(true)
        torch.stop()
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { provider?.unbindAll() }
        provider = null
        runCatching { recognizer.close() }
        executor.shutdown()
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
        const val DECODE_INTERVAL_MS = 300L
        const val OCR_INTERVAL_MS = 600L
        const val PRODUCT_HOLD_MS = 700L
    }
}
