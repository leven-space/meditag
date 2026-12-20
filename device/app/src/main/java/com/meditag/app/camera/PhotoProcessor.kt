package com.meditag.app.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import com.meditag.domain.capture.ImageFingerprint
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** 处理后的照片：≤8MB 的竖直方向 JPEG + 取景框区域的 64 位感知哈希。 */
class ProcessedPhoto(
    val jpeg: ByteArray,
    val fingerprint: Long,
)

/**
 * 把 ImageCapture 返回的 JPEG 处理成可上传的最终照片：
 * 1. 按 rotationDegrees 转正（CameraX 内存回调给的 JPEG 可能带方向）；
 * 2. 用 inSampleSize 解码到长边 ≤2048，避免 1200 万像素原图 OOM；
 * 3. 压到 ≤8MB/张（与后端 max-image-bytes 一致）；
 * 4. 对取景框 ROI 计算 dHash 指纹，供 ViewModel 做重复面拦截。
 */
object PhotoProcessor {

    private const val MAX_SIDE = 2048
    private const val MAX_BYTES = 8 * 1024 * 1024
    private const val FP_WIDTH = 90
    private const val FP_HEIGHT = 45

    fun process(jpegBytes: ByteArray, rotationDegrees: Int): ProcessedPhoto? {
        if (jpegBytes.isEmpty()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > MAX_SIDE || bounds.outHeight / sample > MAX_SIDE) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, options)
                ?: return null
            val upright = rotate(decoded, rotationDegrees)
            if (upright !== decoded) decoded.recycle()
            val scaled = scaleDown(upright, MAX_SIDE)
            if (scaled !== upright) upright.recycle()
            val jpeg = compressUnderLimit(scaled)
            val fingerprint = fingerprintOf(scaled)
            scaled.recycle()
            if (jpeg.isEmpty()) null else ProcessedPhoto(jpeg, fingerprint)
        } catch (e: OutOfMemoryError) {
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun rotate(source: Bitmap, degrees: Int): Bitmap {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return source
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun scaleDown(source: Bitmap, maxSide: Int): Bitmap {
        val longSide = max(source.width, source.height)
        if (longSide <= maxSide) return source
        val ratio = maxSide.toFloat() / longSide
        val width = (source.width * ratio).toInt().coerceAtLeast(1)
        val height = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }

    private fun compressUnderLimit(bitmap: Bitmap): ByteArray {
        var quality = 88
        var bytes: ByteArray
        do {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            bytes = out.toByteArray()
            quality -= 10
        } while (bytes.size > MAX_BYTES && quality > 30)
        return bytes
    }

    /** 取景框区域（按显示方向同一套比例）→ 90×45 灰度 → dHash。 */
    private fun fingerprintOf(bitmap: Bitmap): Long {
        val left = (bitmap.width * RoiSpec.LEFT).toInt().coerceIn(0, bitmap.width - 1)
        val right = (bitmap.width * RoiSpec.RIGHT).toInt().coerceIn(left + 1, bitmap.width)
        val top = (bitmap.height * RoiSpec.TOP).toInt().coerceIn(0, bitmap.height - 1)
        val bottom = (bitmap.height * RoiSpec.BOTTOM).toInt().coerceIn(top + 1, bitmap.height)
        val region = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
        val tiny = Bitmap.createScaledBitmap(region, FP_WIDTH, FP_HEIGHT, true)
        val pixels = IntArray(FP_WIDTH * FP_HEIGHT)
        tiny.getPixels(pixels, 0, FP_WIDTH, 0, 0, FP_WIDTH, FP_HEIGHT)
        if (tiny !== region) tiny.recycle()
        region.recycle()
        val luma = ByteArray(pixels.size) { index ->
            val pixel = pixels[index]
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            ((r * 77 + g * 150 + b * 29) shr 8).toByte()
        }
        return ImageFingerprint.dhash(luma, FP_WIDTH, FP_HEIGHT)
    }
}
