package com.meditag.app.camera

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface

/**
 * 相册图片导入：把系统相册选中的图片按 EXIF 方向转正、降采样到长边 ≤2048、压成 ≤8MB JPEG，
 * 并算好重复面检测用的 dHash（复用 [PhotoProcessor]，与实时取景拍出的照片完全同规格）。
 *
 * 用途有二：老人不便现场拍时可从相册挑药盒照片；开发/验收时可导入现成照片回归识别链路。
 */
object GalleryPhotoImporter {

    fun import(context: Context, uri: Uri): ProcessedPhoto? = try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?.takeIf { it.isNotEmpty() } ?: return null
        PhotoProcessor.process(bytes, exifRotation(context, uri))
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
    }

    /** 相册照片常带 EXIF 方向标记（传感器是横的、显示是竖的），不转正会让药名躺倒。 */
    private fun exifRotation(context: Context, uri: Uri): Int = try {
        val exif = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
            ?: return 0
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Exception) {
        0
    }
}
