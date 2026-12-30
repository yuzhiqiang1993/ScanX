package com.yzq.scanx.core.encode

import android.graphics.Color
import androidx.annotation.ColorInt
import com.yzq.scanx.core.model.BarcodeFormat

/**
 * 一维条码生成参数配置
 *
 * @property format 目标码制，默认 [BarcodeFormat.CODE_128]
 * @property widthPx 目标宽度（像素）
 * @property heightPx 目标高度（像素）
 * @property foregroundColor 条码前景色
 * @property backgroundColor 背景色
 */
data class BarcodeOptions(
    val format: BarcodeFormat = BarcodeFormat.CODE_128,
    val widthPx: Int = DEFAULT_WIDTH_PX,
    val heightPx: Int = DEFAULT_HEIGHT_PX,
    @param:ColorInt val foregroundColor: Int = Color.BLACK,
    @param:ColorInt val backgroundColor: Int = Color.WHITE,
) {
    companion object {
        const val DEFAULT_WIDTH_PX: Int = 600
        const val DEFAULT_HEIGHT_PX: Int = 200
    }
}
