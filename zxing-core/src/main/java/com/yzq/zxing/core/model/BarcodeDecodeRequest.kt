package com.yzq.zxing.core.model

/**
 * 单次条码解码请求上下文
 *
 * @property formats 目标识别码制集合
 * @property tryInverted 是否启用反色码兜底尝试
 * @property roi 归一化裁剪区域；为 null 时表示解码完整画面
 * @property maxBarcodes 单帧最多返回的条码数量（>= 1）
 * @property enableOneDMultiOrientation 启用一维码时是否自动尝试横竖双方向解码
 */
data class BarcodeDecodeRequest(
    val formats: Set<BarcodeFormat> = BarcodeFormat.ALL,
    val tryInverted: Boolean = true,
    val roi: NormalizedRect? = null,
    val maxBarcodes: Int = DEFAULT_MAX_BARCODES,
    val enableOneDMultiOrientation: Boolean = true,
) {
    companion object {
        const val DEFAULT_MAX_BARCODES: Int = 5
    }
}
