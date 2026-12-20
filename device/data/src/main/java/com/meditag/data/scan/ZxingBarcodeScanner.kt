package com.meditag.data.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 基于 ZXing core 的端侧照片条码解码：药盒包装常见的一维码、二维码、GS1 DataMatrix 都能读。
 * 解码在降采样（最长边 ≤1600px）后的像素上做，依次尝试 0°/90°/180°/270° 四个方向；
 * 任何异常都吞掉返回 null，绝不阻塞 AI 识别主流程。
 */
@Singleton
class ZxingBarcodeScanner @Inject constructor() : BarcodeScanner {

    override fun decode(jpeg: ByteArray): String? {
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
            repeat(ROTATIONS) { rotation ->
                decodeOnce(current, currentWidth, currentHeight)?.let { return it }
                if (rotation < ROTATIONS - 1) {
                    val rotated = rotateClockwise(current, currentWidth, currentHeight)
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

    private fun decodeOnce(pixels: IntArray, width: Int, height: Int): String? {
        val source = RGBLuminanceSource(width, height, pixels)
        val binary = BinaryBitmap(HybridBinarizer(source))
        val reader = MultiFormatReader().apply { setHints(HINTS) }
        return try {
            reader.decodeWithState(binary).text?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: NotFoundException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            reader.reset()
        }
    }

    /** 顺时针旋转 90°：旧 (x,y) → 新 (height-1-y, x)，宽高互换。 */
    private fun rotateClockwise(pixels: IntArray, width: Int, height: Int): Triple<IntArray, Int, Int> {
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

    private companion object {
        const val MAX_SIDE_PX = 1600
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
