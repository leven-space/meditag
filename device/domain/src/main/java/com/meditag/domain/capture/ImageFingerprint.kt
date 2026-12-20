package com.meditag.domain.capture

/**
 * 取景框图像的差分感知哈希（dHash 64bit），用于拦截「对着同一面重复拍照」。
 * 算法：把 ROI 亮度平面切成 8 行 × 9 列，逐行比较相邻列块均值大小生成 64 位指纹；
 * 同一面换个角度轻微移动时汉明距离小，翻到另一面（文字布局/底色变化）距离明显变大。
 */
object ImageFingerprint {

    /** 判定为同一面的最大汉明距离（64 位中最多 12 位不同，约 19%）。 */
    const val DUPLICATE_MAX_DISTANCE = 12

    fun dhash(luma: ByteArray, width: Int, height: Int): Long {
        if (width < 9 || height < 8 || luma.size < width * height) return 0L
        var hash = 0L
        var bit = 0
        for (row in 0 until ROWS) {
            val y0 = row * height / ROWS
            val y1 = ((row + 1) * height / ROWS).coerceAtLeast(y0 + 1)
            var previous = -1.0
            for (col in 0 until COLS) {
                val x0 = col * width / COLS
                val x1 = ((col + 1) * width / COLS).coerceAtLeast(x0 + 1)
                var sum = 0L
                var count = 0
                var y = y0
                while (y < y1 && y < height) {
                    var x = x0
                    while (x < x1 && x < width) {
                        sum += luma[y * width + x].toInt() and 0xFF
                        count++
                        x++
                    }
                    y++
                }
                val mean = if (count == 0) 0.0 else sum.toDouble() / count
                if (col > 0 && previous > mean) {
                    hash = hash or (1L shl bit)
                }
                if (col > 0) bit++
                previous = mean
            }
        }
        return hash
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    fun isDuplicate(a: Long, b: Long, maxDistance: Int = DUPLICATE_MAX_DISTANCE): Boolean =
        hammingDistance(a, b) <= maxDistance

    private const val ROWS = 8
    private const val COLS = 9
}
