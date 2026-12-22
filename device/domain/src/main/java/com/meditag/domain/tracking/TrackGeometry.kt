package com.meditag.domain.tracking

import com.meditag.domain.model.NormPoint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 追踪框几何纯函数：四边形包围盒、矩形扩张/裁剪、IoU、角点排序等。
 * 全部在归一化空间工作，不依赖 Android / OpenCV，可直接 JVM 单测。
 */
object TrackGeometry {

    /** 四边形/点集的轴对齐包围盒；空集或含非有限值时返回 null。 */
    fun boundingRect(points: List<NormPoint>): NormRect? {
        if (points.isEmpty()) return null
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (p in points) {
            if (!p.x.isFinite() || !p.y.isFinite()) return null
            minX = min(minX, p.x)
            minY = min(minY, p.y)
            maxX = max(maxX, p.x)
            maxY = max(maxY, p.y)
        }
        if (maxX <= minX || maxY <= minY) return null
        return NormRect(minX, minY, maxX, maxY)
    }

    /** 矩形四角，顺序：左上、右上、右下、左下（与 OpenCV 四边形一致）。 */
    fun corners(rect: NormRect): List<NormPoint> = listOf(
        NormPoint(rect.left, rect.top),
        NormPoint(rect.right, rect.top),
        NormPoint(rect.right, rect.bottom),
        NormPoint(rect.left, rect.bottom),
    )

    fun fromCenter(centerX: Float, centerY: Float, width: Float, height: Float): NormRect =
        NormRect(
            left = centerX - width / 2f,
            top = centerY - height / 2f,
            right = centerX + width / 2f,
            bottom = centerY + height / 2f,
        )

    /** 以中心为锚向四周扩张：[factor] 为总尺寸倍率（1.3 = 外扩 30%）。 */
    fun expand(rect: NormRect, factor: Float): NormRect {
        val f = if (factor.isFinite() && factor > 0f) factor else 1f
        return fromCenter(rect.centerX, rect.centerY, rect.width * f, rect.height * f)
    }

    /** 分别按宽/高倍率扩张（条码是细长条，外扩时纵向通常要放更多）。 */
    fun expand(rect: NormRect, factorX: Float, factorY: Float): NormRect =
        fromCenter(rect.centerX, rect.centerY, rect.width * factorX, rect.height * factorY)

    fun clampToViewport(rect: NormRect): NormRect? = rect.clampedOrNull()

    /** 两个矩形交并比；无效/不相交返回 0。 */
    fun iou(a: NormRect, b: NormRect): Float {
        val left = max(a.left, b.left)
        val top = max(a.top, b.top)
        val right = min(a.right, b.right)
        val bottom = min(a.bottom, b.bottom)
        val interW = right - left
        val interH = bottom - top
        if (interW <= 0f || interH <= 0f) return 0f
        val inter = interW * interH
        val union = a.width * a.height + b.width * b.height - inter
        return if (union <= 0f) 0f else (inter / union).coerceIn(0f, 1f)
    }

    /** 两组等长角点的平均位移（归一化欧氏距离），用于判断主体是否在快速移动。 */
    fun meanCornerDisplacement(a: List<NormPoint>, b: List<NormPoint>): Float {
        if (a.isEmpty() || a.size != b.size) return Float.MAX_VALUE
        var sum = 0.0
        for (i in a.indices) {
            val dx = a[i].x - b[i].x
            val dy = a[i].y - b[i].y
            sum += sqrt((dx * dx + dy * dy).toDouble())
        }
        return (sum / a.size).toFloat()
    }

    /** 宽高比是否落在合理的药盒/药板范围，过滤光流漂移出的怪异框。 */
    fun hasPlausibleAspect(rect: NormRect, minRatio: Float = 0.25f, maxRatio: Float = 4.5f): Boolean {
        if (!rect.isValid) return false
        val ratio = rect.width / rect.height
        return ratio in minRatio..maxRatio || (1f / ratio) in minRatio..maxRatio
    }

    /** 与上一帧相比尺寸是否没有突变（RANSAC 偶发缩放爆炸的闸门）。 */
    fun sizeChangeRatio(prev: NormRect, next: NormRect): Float {
        if (!prev.isValid || !next.isValid) return Float.MAX_VALUE
        val areaRatio = (next.width * next.height) / (prev.width * prev.height)
        return if (areaRatio >= 1f) areaRatio else 1f / areaRatio
    }

    fun distance(a: NormPoint, b: NormPoint): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }

    /** 点是否在矩形内（含边界）。 */
    fun contains(rect: NormRect, p: NormPoint): Boolean =
        p.x >= rect.left && p.x <= rect.right && p.y >= rect.top && p.y <= rect.bottom
}
