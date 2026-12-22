package com.meditag.app.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream

/**
 * 把 CameraX ImageAnalysis 的 YUV_420_888 帧编码成已旋转到显示方向的 JPEG 字节，
 * 供录制中的实时识别送审（只在相机分析单线程调用，约 3 秒最多一次）。
 *
 * 分析分辨率约 640×480，无需再降采样；编码失败返回 null，由调用方释放引擎在途名额并跳过该帧。
 */
object RealtimeFrameEncoder {

    private const val JPEG_QUALITY = 82

    fun encodeJpeg(image: ImageProxy): ByteArray? = runCatching {
        val nv21 = imageToNv21(image)
        val raw = ByteArrayOutputStream().use { out ->
            val yuv = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
            yuv.compressToJpeg(Rect(0, 0, image.width, image.height), JPEG_QUALITY, out)
            out.toByteArray()
        }
        val rotation = image.imageInfo.rotationDegrees
        if (rotation == 0) raw else rotateJpeg(raw, rotation)
    }.getOrNull()

    /**
     * YUV_420_888 三平面 → NV21（Y 平面 + V/U 交错色度）。
     * 兼容色度平面共享同一 buffer（pixelStride=2）与非交错两种常见布局。
     */
    private fun imageToNv21(image: ImageProxy): ByteArray {
        val width = image.width
        val height = image.height
        val ySize = width * height
        val nv21 = ByteArray(ySize + ySize / 2)

        val yPlane = image.planes[0]
        val yBuffer = yPlane.buffer
        val yRowStride = yPlane.rowStride
        if (yRowStride == width) {
            yBuffer.position(0)
            yBuffer.get(nv21, 0, ySize)
        } else {
            var position = 0
            for (row in 0 until height) {
                yBuffer.position(row * yRowStride)
                yBuffer.get(nv21, position, width)
                position += width
            }
        }

        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val uBuffer = uPlane.buffer
        val vBuffer = vPlane.buffer
        val chromaWidth = width / 2
        val chromaHeight = height / 2
        var chromaPosition = ySize

        // 按各 plane 自己的 row/pixelStride 读取 VU 对：
        // 同时兼容半平面交错（pixelStride=2）与独立色度平面，避免错读成同一色度。
        for (row in 0 until chromaHeight) {
            val vRowStart = row * vPlane.rowStride
            val uRowStart = row * uPlane.rowStride
            for (col in 0 until chromaWidth) {
                nv21[chromaPosition++] = vBuffer.get(vRowStart + col * vPlane.pixelStride)
                nv21[chromaPosition++] = uBuffer.get(uRowStart + col * uPlane.pixelStride)
            }
        }
        return nv21
    }

    /** 按 CameraX 旋转角把 JPEG 转正（药盒文字方向必须正确，模型才可读）。 */
    private fun rotateJpeg(bytes: ByteArray, rotationDegrees: Int): ByteArray {
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        val output = ByteArrayOutputStream()
        rotated.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
        if (rotated !== decoded) rotated.recycle()
        decoded.recycle()
        return output.toByteArray()
    }
}
