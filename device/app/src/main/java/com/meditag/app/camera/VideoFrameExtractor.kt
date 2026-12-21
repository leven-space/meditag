package com.meditag.app.camera

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import com.meditag.domain.capture.VideoCapturePlan
import com.meditag.presentation.EntryViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/**
 * 从引导录制的 MP4 中按 [VideoCapturePlan.sampleFrames] 抽帧：
 * - 用 MediaMetadataRetriever 取实际时长，按计划时间点 OPTION_CLOSEST 精确取帧；
 * - 每帧长边缩到 ≤1280、JPEG 质量 82（超过 1.5MB 自动降质），控制多模态请求体大小；
 * - 视频过短/解码失败返回空列表，由 ViewModel 提示重录。
 */
internal object VideoFrameExtractor {
    private const val MAX_SIDE = 1280
    private const val MAX_FRAME_BYTES = 1536 * 1024
    private const val INITIAL_QUALITY = 82
    private const val MIN_QUALITY = 40

    fun extract(videoFile: File): List<EntryViewModel.CapturedPhoto> {
        if (!videoFile.exists() || videoFile.length() == 0L) return emptyList()
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val specs = VideoCapturePlan.sampleFrames(durationMs)
            if (specs.isEmpty()) return emptyList()
            val videoWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val videoHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            specs.mapNotNull { spec ->
                val bitmap = frameAt(retriever, spec.atMs, videoWidth, videoHeight, rotation)
                    ?: return@mapNotNull null
                val jpeg = runCatching { compress(bitmap) }.getOrNull()
                if (jpeg == null || jpeg.isEmpty()) {
                    null
                } else {
                    EntryViewModel.CapturedPhoto(
                        face = spec.face,
                        bytes = jpeg,
                        label = spec.label,
                        capturedAtMs = spec.atMs,
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * 优先用 getScaledFrameAtTime 直接解出目标尺寸（API 27+），省掉全分辨率解码 + 缩放拷贝；
     * 元数据缺失或低版本回退到 getFrameAtTime。
     */
    private fun frameAt(
        retriever: MediaMetadataRetriever,
        atMs: Long,
        videoWidth: Int,
        videoHeight: Int,
        rotation: Int,
    ): Bitmap? {
        val timeUs = atMs * 1000L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && videoWidth > 0 && videoHeight > 0) {
            val rotated = rotation == 90 || rotation == 270
            val displayWidth = if (rotated) videoHeight else videoWidth
            val displayHeight = if (rotated) videoWidth else videoHeight
            val ratio = minOf(1f, MAX_SIDE.toFloat() / max(displayWidth, displayHeight))
            val dstWidth = (displayWidth * ratio).toInt().coerceAtLeast(1)
            val dstHeight = (displayHeight * ratio).toInt().coerceAtLeast(1)
            runCatching {
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, dstWidth, dstHeight)
            }.getOrNull()?.let { return it }
        }
        return runCatching {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
        }.getOrNull()
    }

    private fun compress(bitmap: Bitmap): ByteArray? {
        val scaled = scaleDown(bitmap, MAX_SIDE)
        return try {
            var quality = INITIAL_QUALITY
            var bytes: ByteArray
            do {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                bytes = out.toByteArray()
                quality -= 10
            } while (bytes.size > MAX_FRAME_BYTES && quality >= MIN_QUALITY)
            bytes
        } finally {
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
        }
    }

    private fun scaleDown(source: Bitmap, maxSide: Int): Bitmap {
        val longSide = max(source.width, source.height)
        if (longSide <= maxSide) return source
        val ratio = maxSide.toFloat() / longSide
        val width = (source.width * ratio).toInt().coerceAtLeast(1)
        val height = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }
}
