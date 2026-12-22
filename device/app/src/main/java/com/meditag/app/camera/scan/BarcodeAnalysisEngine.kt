package com.meditag.app.camera.scan

import android.graphics.Bitmap
import android.os.Handler
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.meditag.app.camera.LumaRoi
import com.meditag.data.scan.BarcodeScanner
import com.meditag.domain.scan.BarcodeKind
import com.meditag.domain.scan.BarcodeResult
import com.meditag.domain.scan.TraceCodeDetector
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 条码/追溯码分析引擎（从旧 BarcodeScanViewfinder 抽出，供统一相机会话复用）。
 *
 * 保留经过真机验证的节拍：
 * - 每 [DECODE_INTERVAL_MS] 跑一次 ZXing（整帧 Y 灰度，四方向在 scanner 内部重试）；
 * - 每 [OCR_INTERVAL_MS] 跑一次 ML Kit 中文 OCR，从盒面印刷字里找 20 位追溯码 / GS1 串；
 * - [Mode.INTERACTIVE]：追溯码立即返回；普通商品码先挂起 [PRODUCT_HOLD_MS]，给 OCR 留窗口找旁边的
 *   追溯码，命中任一即闩定（旧扫码弹窗行为，一次会话只出一个结果）；
 * - [Mode.SILENT]：统一相机 AI 态后台静默读码，不闩定，按文本去重节流后把所有码（含商品码，
 *   其 GS1 日期同样是证据）回调给上层做种子纠偏与 [com.meditag.domain.scan.CodeEvidenceMerger] 合并。
 *
 * 所有 [onFrame] 调用必须来自同一个相机分析线程；结果统一切到 [mainHandler] 回调。
 */
class BarcodeAnalysisEngine(
    private val scanner: BarcodeScanner,
    private val mode: Mode,
    private val mainHandler: Handler,
    private val onResult: (BarcodeResult) -> Unit,
) {
    enum class Mode { INTERACTIVE, SILENT }

    private val recognizer: TextRecognizer =
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    private val ocrInFlight = AtomicBoolean(false)

    // INTERACTIVE 闩与商品码等待窗口。
    private val found = AtomicBoolean(false)
    @Volatile private var pendingProduct: BarcodeResult? = null
    @Volatile private var pendingAt = 0L

    // SILENT 文本去重：codeText → 上次回调的 elapsedRealtime。
    private val lastEmittedAt = ConcurrentHashMap<String, Long>()

    private var lastDecodeAt = 0L
    private var lastOcrAt = 0L

    // release() 在主线程写、分析线程读，需保证可见性。
    @Volatile private var released = false

    /** 复用像素缓冲：避免每次 OCR 重复分配 IntArray。 */
    private var pixelBuffer: IntArray? = null

    /**
     * 该时刻是否值得为读码做一次整帧降采样（ZXing/OCR 节拍均未到点则跳过，省掉整帧读取开销）。
     * 调用方应先判断本方法再读取整帧灰度并调用 [onFrame]。
     */
    fun acceptsFrame(now: Long = SystemClock.elapsedRealtime()): Boolean {
        if (released) return false
        if (mode == Mode.INTERACTIVE && found.get()) return false
        val decodeDue = now - lastDecodeAt >= DECODE_INTERVAL_MS
        val ocrDue = now - lastOcrAt >= OCR_INTERVAL_MS && ocrInFlight.get().not()
        return decodeDue || ocrDue
    }

    /** 处理一帧已降采样的整帧灰度（调用方负责读取与 proxy.close）。 */
    fun onFrame(frame: LumaRoi, now: Long = SystemClock.elapsedRealtime()) {
        if (released) return
        if (mode == Mode.INTERACTIVE && found.get()) return

        if (now - lastDecodeAt >= DECODE_INTERVAL_MS) {
            lastDecodeAt = now
            val result = scanner.decodeLuma(frame.luma, frame.width, frame.height)
            if (result != null) handleDecoded(result, now)
        }

        if (now - lastOcrAt >= OCR_INTERVAL_MS && ocrInFlight.compareAndSet(false, true)) {
            lastOcrAt = now
            runOcr(frame)
        }

        if (mode == Mode.INTERACTIVE) {
            val pending = pendingProduct
            if (pending != null && now - pendingAt >= PRODUCT_HOLD_MS &&
                found.compareAndSet(false, true)
            ) {
                pendingProduct = null
                postResult(pending)
            }
        }
    }

    private fun handleDecoded(result: BarcodeResult, now: Long) {
        if (mode == Mode.SILENT) {
            emitSilent(result, now)
            return
        }
        if (result.kind == BarcodeKind.TRACE_CODE) {
            if (found.compareAndSet(false, true)) postResult(result)
            return
        }
        // 普通商品条码先记下，给 OCR 一点时间找印在旁边的 20 位追溯码。
        if (pendingProduct == null) {
            pendingProduct = result
            pendingAt = now
        }
    }

    /** SILENT 模式按码文本节流：同一码 [SILENT_SAME_CODE_MS] 内不重复回调，不同码立即放行。 */
    private fun emitSilent(result: BarcodeResult, now: Long) {
        val key = result.text
        val last = lastEmittedAt[key]
        if (last != null && now - last < SILENT_SAME_CODE_MS) return
        lastEmittedAt[key] = now
        // 控制 map 体积：超量时清掉最旧的一批（码种类通常很少）。
        if (lastEmittedAt.size > MAX_TRACKED_CODES) {
            lastEmittedAt.entries.sortedBy { it.value }.take(lastEmittedAt.size - MAX_TRACKED_CODES + 8)
                .forEach { lastEmittedAt.remove(it.key) }
        }
        postResult(result)
    }

    /** OCR 找印在盒面的 20 位追溯码 / GS1 串，命中即优先返回。 */
    private fun runOcr(frame: LumaRoi) {
        val bitmap = bitmapFromLuma(frame)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { ocrResult ->
                if (released) return@addOnSuccessListener
                val code = TraceCodeDetector.findInText(ocrResult.text) ?: return@addOnSuccessListener
                val result = BarcodeResult(code, "OCR_TRACE", BarcodeKind.TRACE_CODE)
                if (mode == Mode.INTERACTIVE) {
                    if (found.compareAndSet(false, true)) postResult(result)
                } else {
                    emitSilent(result, SystemClock.elapsedRealtime())
                }
            }
            .addOnFailureListener { }
            .addOnCompleteListener {
                bitmap.recycle()
                ocrInFlight.set(false)
            }
    }

    private fun postResult(result: BarcodeResult) {
        mainHandler.post { if (!released) onResult(result) }
    }

    /** INTERACTIVE 模式下重新扫码（清空闩与等待窗口）；SILENT 模式无需调用。 */
    fun resetLatch() {
        found.set(false)
        pendingProduct = null
        pendingAt = 0L
        lastDecodeAt = 0L
        lastOcrAt = 0L
    }

    fun release() {
        released = true
        found.set(true)
        pendingProduct = null
        lastEmittedAt.clear()
        runCatching { recognizer.close() }
    }

    private fun bitmapFromLuma(roi: LumaRoi): Bitmap {
        val size = roi.width * roi.height
        val pixels = pixelBuffer?.takeIf { it.size == size } ?: IntArray(size).also { pixelBuffer = it }
        for (index in 0 until size) {
            val y = roi.luma[index].toInt() and 0xFF
            pixels[index] = (0xFF shl 24) or (y shl 16) or (y shl 8) or y
        }
        // createBitmap 会复制像素数据，pixels 可立即复用于下一次 OCR。
        return Bitmap.createBitmap(pixels, roi.width, roi.height, Bitmap.Config.ARGB_8888)
    }

    private companion object {
        const val DECODE_INTERVAL_MS = 300L
        const val OCR_INTERVAL_MS = 600L
        const val PRODUCT_HOLD_MS = 700L
        const val SILENT_SAME_CODE_MS = 2000L
        const val MAX_TRACKED_CODES = 32
    }
}
