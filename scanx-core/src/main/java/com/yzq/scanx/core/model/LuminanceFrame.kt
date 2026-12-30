package com.yzq.scanx.core.model

/**
 * 单帧灰度亮度数据（Y 平面紧凑存储），供解码器与单测直接消费
 *
 * @property data 按行紧密排列的亮度字节数组，长度至少为 width * height
 * @property width 图像宽度（像素）
 * @property height 图像高度（像素）
 * @property rotationDegrees 已应用或声明的顺时针旋转角度
 */
class LuminanceFrame(
    val data: ByteArray,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int = 0,
)
