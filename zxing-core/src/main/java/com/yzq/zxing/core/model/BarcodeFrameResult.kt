package com.yzq.zxing.core.model

/**
 * 单帧多码解码结果快照（宽高为旋转矫正后的 upright 图像尺寸）
 *
 * @property barcodes 当前帧检测到的全部条码（按置信/读取顺序排列）
 * @property frameWidth 已旋转 upright 图像宽度（像素）
 * @property frameHeight 已旋转 upright 图像高度（像素）
 * @property timestampMs 本帧完成时间戳（毫秒）
 */
data class BarcodeFrameResult(
    val barcodes: List<BarcodeData>,
    val frameWidth: Int,
    val frameHeight: Int,
    val timestampMs: Long = System.currentTimeMillis(),
)
