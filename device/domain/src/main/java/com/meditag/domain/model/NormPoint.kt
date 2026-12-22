package com.meditag.domain.model

/**
 * 归一化坐标点：[x]/[y] ∈ 0..1，相对某张图像或某个视口的宽高。
 *
 * 相机/追踪/Overlay 各层之间一律传递归一化坐标，由具体层按自己的像素尺寸展开，
 * 避免 sensor 方向、旋转、FILL_CENTER 裁切在层间泄漏。
 */
data class NormPoint(val x: Float, val y: Float)
