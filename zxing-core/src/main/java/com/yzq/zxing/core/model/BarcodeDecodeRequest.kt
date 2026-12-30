package com.yzq.zxing.core.model

/**
 * 单次条码解码请求上下文
 *
 * @property formats 目标识别码制集合
 * @property tryInverted 是否启用反色码兜底尝试
 * @property roi 归一化裁剪区域；为 null 时表示解码完整画面
 */
data class BarcodeDecodeRequest(
    val formats: Set<BarcodeFormat> = BarcodeFormat.ALL,
    val tryInverted: Boolean = true,
    val roi: NormalizedRect? = null,
)
