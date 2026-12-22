package com.meditag.data.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer
import com.meditag.domain.scan.BarcodePointGeometry
import com.meditag.domain.scan.BarcodeResult
import com.meditag.domain.scan.TraceCodeDetector
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 基于 ZXing core 的端侧解码：药盒常见的一维码、二维码、GS1 DataMatrix 都能读。
 *
 * 两条输入路径：
 * - `decodeDetailed(jpeg)`：已拍下的药盒照片，降采样到 ≤1600px 后按 0/90/180/270° 尝试；
 * - `decodeLuma(...)`：相机实时帧的 Y 平面灰度，不编码 JPEG，直接给 `PlanarYUVLuminanceSource`。
 *
 * 任何异常都吞掉返回 null，绝不阻塞 AI 识别主流程。
 */
@Singleton
class ZxingBarcodeScanner @Inject constructor() : BarcodeScanner {

    override fun decodeDetailed(jpeg: ByteArray): BarcodeResult? {
        if (jpeg.isEmpty()) return null
        val bitmap = decodeDownsampled(jpeg) ?: return null
        return try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return null
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            var current = pixels
            var currentWidth = width
            var currentHeight = height
            val reader = newReader()
            repeat(ROTATIONS) { rotation ->
                decodeOnce(reader, RGBLuminanceSource(currentWidth, currentHeight, current))?.let {
                    return classify(it)
                }
                if (rotation < ROTATIONS - 1) {
                    val rotated = rotatePixelsClockwise(current, currentWidth, currentHeight)
                    current = rotated.first
                    currentWidth = rotated.second
                    currentHeight = rotated.third
                }
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            bitmap.recycle()
        }
    }

    /** 相机帧灰度：四个方向各试一次（药盒横放/竖放都能读）。 */
    override fun decodeLuma(luma: ByteArray, width: Int, height: Int): BarcodeResult? {
        if (luma.isEmpty() || width <= 0 || height <= 0 || luma.size < width * height) return null
        return try {
            var current = luma
            var currentWidth = width
            var currentHeight = height
            val reader = newReader()
            repeat(ROTATIONS) { rotation ->
                val source = PlanarYUVLuminanceSource(
                    current, currentWidth, currentHeight,
                    0, 0, currentWidth, currentHeight,
                    false,
                )
                decodeOnce(reader, source)?.let { decoded ->
                    return classifyLuma(decoded, rotation, currentWidth, currentHeight)
                }
                if (rotation < ROTATIONS - 1) {
                    val rotated = rotateLumaClockwise(current, currentWidth, currentHeight)
                    current = rotated.first
                    currentWidth = rotated.second
                    currentHeight = rotated.third
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun newReader(): MultiFormatReader = MultiFormatReader().apply { setHints(HINTS) }

    private fun decodeOnce(reader: MultiFormatReader, source: LuminanceSource): Result? {
        val binary = BinaryBitmap(HybridBinarizer(source))
        return try {
            reader.decodeWithState(binary)
        } catch (_: NotFoundException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            reader.reset()
        }
    }

    private fun classify(result: Result): BarcodeResult? {
        val text = result.text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return TraceCodeDetector.classify(text, result.barcodeFormat?.name.orEmpty())
    }

    /**
     * 实时帧解码分类：在 [classify] 基础上，把 ZXing 角点从「旋转后位图」反变换回原始分析帧
     * 并归一化，供主体种子/动态框纠偏使用。
     */
    private fun classifyLuma(
        result: Result,
        rotation: Int,
        rotatedWidth: Int,
        rotatedHeight: Int,
    ): BarcodeResult? {
        val base = classify(result) ?: return null
        val rawPoints = result.resultPoints?.map { it.x to it.y }.orEmpty()
        val points = BarcodePointGeometry.unrotateNormalize(
            points = rawPoints,
            rotatedWidth = rotatedWidth,
            rotatedHeight = rotatedHeight,
            rotations = rotation,
        )
        return base.copy(points = points)
    }

    private fun decodeDownsampled(jpeg: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > MAX_SIDE_PX) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options) }.getOrNull()
    }

    /** 顺时针旋转 90°：旧 (x,y) → 新 (height-1-y, x)，宽高互换。 */
    private fun rotatePixelsClockwise(pixels: IntArray, width: Int, height: Int): Triple<IntArray, Int, Int> {
        val rotated = IntArray(pixels.size)
        for (y in 0 until height) {
            val rowOffset = y * width
            val newX = height - 1 - y
            for (x in 0 until width) {
                rotated[x * height + newX] = pixels[rowOffset + x]
            }
        }
        return Triple(rotated, height, width)
    }

    private fun rotateLumaClockwise(luma: ByteArray, width: Int, height: Int): Triple<ByteArray, Int, Int> {
        val rotated = ByteArray(luma.size)
        for (y in 0 until height) {
            val rowOffset = y * width
            val newX = height - 1 - y
            for (x in 0 until width) {
                rotated[x * height + newX] = luma[rowOffset + x]
            }
        }
        return Triple(rotated, height, width)
    }

    private companion object {
        const val MAX_SIDE_PX = 1600
        /** 四个方向各试一次（GS1 DataMatrix 对旋转方向敏感，药盒横放/竖放都能读）。 */
        const val ROTATIONS = 4

        val HINTS: Map<DecodeHintType, Any> = mapOf(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.POSSIBLE_FORMATS to listOf(
                BarcodeFormat.CODE_128,
                BarcodeFormat.EAN_13,
                BarcodeFormat.EAN_8,
                BarcodeFormat.UPC_A,
                BarcodeFormat.QR_CODE,
                BarcodeFormat.DATA_MATRIX,
                BarcodeFormat.CODE_39,
                BarcodeFormat.ITF,
            ),
            DecodeHintType.CHARACTER_SET to "UTF-8",
        )
    }
}
