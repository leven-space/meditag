package com.meditag.app.camera.tracking

import android.util.Log
import com.meditag.domain.model.NormPoint
import com.meditag.domain.tracking.NormRect
import org.opencv.android.OpenCVLoader
import org.opencv.calib3d.Calib3d
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.core.TermCriteria
import org.opencv.imgproc.Imgproc
import org.opencv.video.Video
import kotlin.math.hypot

/** OpenCV 原生库初始化状态；初始化失败时 [OpenCvSubjectTracker] 全部安全降级为空结果。 */
object OpenCvRuntime {
    @Volatile
    var available: Boolean = false
        private set

    @Volatile
    private var initialized = false

    fun init() {
        if (initialized) return
        initialized = true
        available = runCatching { OpenCVLoader.initLocal() }
            .onFailure { Log.w(TAG, "OpenCV init failed; subject tracking disabled", it) }
            .getOrDefault(false)
        Log.i(TAG, "OpenCV initLocal available=$available")
    }

    private const val TAG = "OpenCvRuntime"
}

/** 单帧跟踪结果：[corners] 为未旋转降采样 sensor 帧的归一化四角（顺序沿用种子 TL/TR/BR/BL）。 */
data class CvTrackResult(
    val corners: List<NormPoint>,
    val confidence: Float,
    val inlierRatio: Float,
    val pointCount: Int,
)

/**
 * 单一刚体（整个药盒/药板）的端侧视觉跟踪器，全部调用 confined 到相机分析线程。
 *
 * 流程（设计文档 §5.3，自行实现，未复制任何无 license 示例代码）：
 * 1. [start] 在种子矩形内用 goodFeaturesToTrack 取最多 [MAX_FEATURES] 个角点；
 * 2. 每次 [track] 用金字塔 LK 前向跟踪，再反向 LK 做前后向误差 + 帧间跳变过滤；
 * 3. 幸存点对应关系经 estimateAffinePartial2D + RANSAC 求相似变换（旋转/缩放/平移），
 *    作用于主体四角得到新四边形；
 * 4. 可靠点/内点不足、变换异常或面积突变时返回 null（调用方走 LOST/重捕），且不污染上一稳定状态。
 *
 * 坐标：输入灰度为 [com.meditag.app.camera.FullFrameLuma] 产出的未旋转 sensor 降采样帧，
 * 输出归一化到该帧；与条码 [com.meditag.domain.scan.BarcodeResult.points] 同一空间。
 */
class OpenCvSubjectTracker {

    private var prevGray: Mat? = null
    private var prevPoints: MatOfPoint2f? = null
    private var quad: Array<Point>? = null
    private var frameW = 0
    private var frameH = 0

    /** 是否已成功播种且持有上一帧；false 时调用方应先 [start]。 */
    val isSeeded: Boolean get() = quad != null && prevGray != null && prevPoints != null

    /** 清空全部原生资源（可在退出采集/会话停止时调用，之后可重新 [start]）。 */
    fun reset() {
        runCatching { prevGray?.release() }
        runCatching { prevPoints?.release() }
        prevGray = null
        prevPoints = null
        quad = null
        frameW = 0
        frameH = 0
    }

    /**
     * 用 sensor 归一化种子矩形初始化首帧，或用新种子原子重播种。
     *
     * 种子过小、区内检不到角点（纯白/严重失焦）或构造异常时返回 false，并且**保留上一帧轨迹与
     * 原生资源**：老人在已锁定状态下误点白墙/失焦区不能先销毁正在跟踪的主体（旧实现首行 reset
     * 会让 isSeeded 变 false，配合缺失心跳缺失把状态机永久冻在旧框）。调用方可按重试预算稍后
     * 用同一/新种子重试；[reset] 仍用于退出采集时显式释放全部资源。
     */
    fun start(gray: ByteArray, width: Int, height: Int, seed: NormRect): Boolean {
        if (!OpenCvRuntime.available || width <= 0 || height <= 0 || gray.size < width * height) return false
        val image = Mat(height, width, CvType.CV_8UC1)
        var cornersMat: MatOfPoint? = null
        var mask: Mat? = null
        var newPoints: MatOfPoint2f? = null
        // 仅当新轨迹已提交到字段后置 true：此时 image/newPoints 归字段所有，finally 不能释放。
        var committed = false
        return try {
            image.put(0, 0, gray)
            val x0 = (seed.left * width).toDouble().coerceIn(0.0, (width - 1).toDouble())
            val y0 = (seed.top * height).toDouble().coerceIn(0.0, (height - 1).toDouble())
            val x1 = (seed.right * width).toDouble().coerceIn(x0 + MIN_SEED_PX, width.toDouble())
            val y1 = (seed.bottom * height).toDouble().coerceIn(y0 + MIN_SEED_PX, height.toDouble())
            if (x1 - x0 < MIN_SEED_PX || y1 - y0 < MIN_SEED_PX) {
                return false
            }
            mask = Mat.zeros(height, width, CvType.CV_8UC1)
            Imgproc.rectangle(mask, Point(x0, y0), Point(x1, y1), Scalar(255.0), -1)

            cornersMat = MatOfPoint()
            Imgproc.goodFeaturesToTrack(
                image,
                cornersMat,
                MAX_FEATURES,
                QUALITY_LEVEL,
                MIN_DISTANCE_PX,
                mask,
                BLOCK_SIZE,
                false,
                0.04,
            )
            val found = cornersMat.toArray()
            if (found.isEmpty()) {
                false
            } else {
                // 所有新资源先构造完成，再释放旧轨迹并一次性提交字段，保证失败时旧轨迹仍可继续 track。
                val points = MatOfPoint2f(*found)
                newPoints = points
                val newQuad = arrayOf(Point(x0, y0), Point(x1, y0), Point(x1, y1), Point(x0, y1))
                prevGray?.release()
                prevPoints?.release()
                prevGray = image
                prevPoints = points
                quad = newQuad
                frameW = width
                frameH = height
                committed = true
                true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "start failed", t)
            // 已提交后异常意味着字段可能持有半更新资源，交给 reset 统一释放；未提交则旧轨迹原样保留。
            if (committed) reset()
            false
        } finally {
            cornersMat?.release()
            mask?.release()
            if (!committed) {
                newPoints?.release()
                image.release()
            }
        }
    }

    /**
     * 推进一帧并返回跟踪结果；任何不可靠/异常情况返回 null（内部保留上一稳定帧，便于下一帧重试）。
     * 所有临时 Mat 在返回前释放；成功时仅保留新的灰度帧、幸存点与四角。
     */
    fun track(gray: ByteArray, width: Int, height: Int): CvTrackResult? {
        val oldGray = prevGray
        val oldPoints = prevPoints
        val oldQuad = quad
        if (!OpenCvRuntime.available || oldGray == null || oldPoints == null || oldQuad == null) return null
        if (width != frameW || height != frameH || gray.size < width * height) return null

        val current = Mat(height, width, CvType.CV_8UC1)
        var nextPoints: MatOfPoint2f? = null
        var status: MatOfByte? = null
        var errors: MatOfFloat? = null
        var backPoints: MatOfPoint2f? = null
        var backStatus: MatOfByte? = null
        var backErrors: MatOfFloat? = null
        var goodPrev: MatOfPoint2f? = null
        var goodNext: MatOfPoint2f? = null
        var inliers: Mat? = null
        var affine: Mat? = null
        var committed = false

        try {
            current.put(0, 0, gray)

            nextPoints = MatOfPoint2f()
            status = MatOfByte()
            errors = MatOfFloat()
            Video.calcOpticalFlowPyrLK(
                oldGray, current, oldPoints, nextPoints, status, errors,
                WIN_SIZE, MAX_LEVEL, TERM_CRITERIA,
            )

            // 反向 LK：用 next 点回追到上一帧，前后向误差大的点判为漂移/错误匹配。
            backPoints = MatOfPoint2f()
            backStatus = MatOfByte()
            backErrors = MatOfFloat()
            Video.calcOpticalFlowPyrLK(
                current, oldGray, nextPoints, backPoints, backStatus, backErrors,
                WIN_SIZE, MAX_LEVEL, TERM_CRITERIA,
            )

            val p0 = oldPoints.toArray()
            val p1 = nextPoints.toArray()
            val pb = backPoints.toArray()
            val sForward = status.toArray()
            val sBackward = backStatus.toArray()
            val count = minOf(p0.size, p1.size, pb.size, sForward.size, sBackward.size)
            // 帧间单点位移上限取短边的 22%，兼顾手持抖动与快速移动，又能剔除明显错配。
            val maxJumpPx = minOf(width, height) * MAX_POINT_JUMP_FRACTION
            val survivorsPrev = ArrayList<Point>(count)
            val survivorsNext = ArrayList<Point>(count)
            for (i in 0 until count) {
                if (sForward[i].toInt() != 1 || sBackward[i].toInt() != 1) continue
                val forwardBackError = hypot(p1[i].x - pb[i].x, p1[i].y - pb[i].y)
                if (forwardBackError > MAX_FB_ERROR_PX) continue
                val jump = hypot(p1[i].x - p0[i].x, p1[i].y - p0[i].y)
                if (jump > maxJumpPx) continue
                survivorsPrev.add(p0[i])
                survivorsNext.add(p1[i])
            }
            if (survivorsPrev.size < MIN_POINTS) return null

            goodPrev = MatOfPoint2f(*survivorsPrev.toTypedArray())
            goodNext = MatOfPoint2f(*survivorsNext.toTypedArray())
            inliers = Mat()
            affine = Calib3d.estimateAffinePartial2D(
                goodPrev,
                goodNext,
                inliers,
                Calib3d.RANSAC,
                RANSAC_REPROJ_THRESHOLD,
                MAX_ITERS,
                CONFIDENCE,
                REFINE_ITERS,
            )
            if (affine == null || affine.empty() || affine.rows() != 2 || affine.cols() != 3) return null

            val m0 = DoubleArray(3)
            val m1 = DoubleArray(3)
            affine.get(0, 0, m0)
            affine.get(1, 0, m1)

            val inlierCount = if (inliers != null && !inliers.empty()) Core.countNonZero(inliers) else 0
            val inlierRatio = inlierCount.toFloat() / survivorsPrev.size
            if (inlierCount < MIN_INLIERS || inlierRatio < MIN_INLIER_RATIO) return null

            val nextQuad = Array(4) { i ->
                val x = oldQuad[i].x
                val y = oldQuad[i].y
                Point(
                    m0[0] * x + m0[1] * y + m0[2],
                    m1[0] * x + m1[1] * y + m1[2],
                )
            }
            if (!quadPlausible(nextQuad, oldQuad, width, height)) return null

            // 提交新状态：释放旧灰度/旧点，保留 current 与新幸存点。
            oldGray.release()
            oldPoints.release()
            prevGray = current
            prevPoints = MatOfPoint2f(*survivorsNext.toTypedArray())
            quad = nextQuad
            committed = true

            val corners = nextQuad.map { q ->
                NormPoint(
                    x = (q.x / width).coerceIn(-OUT_OF_FRAME_FRACTION, 1.0 + OUT_OF_FRAME_FRACTION).toFloat(),
                    y = (q.y / height).coerceIn(-OUT_OF_FRAME_FRACTION, 1.0 + OUT_OF_FRAME_FRACTION).toFloat(),
                )
            }
            val pointScore = (survivorsNext.size.toFloat() / TARGET_POINT_SCORE).coerceIn(0f, 1f)
            val confidence = (CONFIDENCE_INLIER_WEIGHT * inlierRatio +
                CONFIDENCE_POINT_WEIGHT * pointScore).coerceIn(0f, 1f)
            return CvTrackResult(corners, confidence, inlierRatio, survivorsNext.size)
        } catch (t: Throwable) {
            Log.w(TAG, "track failed", t)
            return null
        } finally {
            nextPoints?.release()
            status?.release()
            errors?.release()
            backPoints?.release()
            backStatus?.release()
            backErrors?.release()
            goodPrev?.release()
            goodNext?.release()
            inliers?.release()
            affine?.release()
            if (!committed) current.release()
        }
    }

    /** 变换后四角的几何闸门：有限、未大面积出画、面积不过小、相对上一帧无突变。 */
    private fun quadPlausible(next: Array<Point>, old: Array<Point>, width: Int, height: Int): Boolean {
        if (next.any { !it.x.isFinite() || !it.y.isFinite() }) return false
        val minX = next.minOf { it.x }
        val maxX = next.maxOf { it.x }
        val minY = next.minOf { it.y }
        val maxY = next.maxOf { it.y }
        if (minX < -OUT_OF_FRAME_FRACTION * width || maxX > (1 + OUT_OF_FRAME_FRACTION) * width) return false
        if (minY < -OUT_OF_FRAME_FRACTION * height || maxY > (1 + OUT_OF_FRAME_FRACTION) * height) return false

        val newArea = polygonArea(next)
        if (newArea < width.toDouble() * height * MIN_AREA_FRACTION) return false
        val oldArea = polygonArea(old)
        if (oldArea > 1.0) {
            val areaRatio = maxOf(newArea / oldArea, oldArea / newArea)
            if (areaRatio > MAX_AREA_RATIO) return false
        }
        return true
    }

    private fun polygonArea(points: Array<Point>): Double {
        var sum = 0.0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            sum += a.x * b.y - b.x * a.y
        }
        return kotlin.math.abs(sum) / 2.0
    }

    private companion object {
        const val TAG = "OpenCvSubjectTracker"

        const val MAX_FEATURES = 150
        const val QUALITY_LEVEL = 0.01
        const val MIN_DISTANCE_PX = 8.0
        const val BLOCK_SIZE = 7
        const val MIN_SEED_PX = 16.0

        const val MAX_LEVEL = 3
        val WIN_SIZE = Size(21.0, 21.0)
        val TERM_CRITERIA = TermCriteria(TermCriteria.COUNT or TermCriteria.EPS, 30, 0.01)

        const val MAX_FB_ERROR_PX = 3.0
        const val MAX_POINT_JUMP_FRACTION = 0.22f

        const val MIN_POINTS = 12
        const val MIN_INLIERS = 8
        const val MIN_INLIER_RATIO = 0.5f
        const val RANSAC_REPROJ_THRESHOLD = 3.0
        const val MAX_ITERS = 2000L
        const val CONFIDENCE = 0.99
        const val REFINE_ITERS = 10L

        const val OUT_OF_FRAME_FRACTION = 0.25
        const val MIN_AREA_FRACTION = 0.004
        const val MAX_AREA_RATIO = 3.5

        const val TARGET_POINT_SCORE = 60f
        const val CONFIDENCE_INLIER_WEIGHT = 0.6f
        const val CONFIDENCE_POINT_WEIGHT = 0.4f
    }
}
