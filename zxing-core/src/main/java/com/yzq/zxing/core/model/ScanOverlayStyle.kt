package com.yzq.zxing.core.model

import android.os.Parcelable
import androidx.annotation.ColorInt
import kotlinx.parcelize.Parcelize

/**
 * 扫描框视觉样式配置
 *
 * @property cornerColor 四角 L 形高亮色
 * @property scanLineColor 扫描线颜色
 * @property frameBorderColor 取景框细边框颜色，为 null 时不绘制边框
 * @property maskColor 取景框外半透明遮罩颜色
 * @property frameWidthRatio 取景框宽度相对视图宽度的比例，取值范围 [0.4f, 0.9f]
 * @property frameVerticalBias 取景框中心垂直位置比例，取值范围 [0.25f, 0.7f]
 * @property hintText 取景框下方提示文案，为 null 时使用默认多语言文案
 */
@Parcelize
data class ScanOverlayStyle(
    @ColorInt val cornerColor: Int = DEFAULT_CORNER_COLOR,
    @ColorInt val scanLineColor: Int = DEFAULT_SCAN_LINE_COLOR,
    @ColorInt val frameBorderColor: Int? = null,
    @ColorInt val maskColor: Int = DEFAULT_MASK_COLOR,
    val frameWidthRatio: Float = DEFAULT_FRAME_WIDTH_RATIO,
    val frameVerticalBias: Float = DEFAULT_FRAME_VERTICAL_BIAS,
    val hintText: String? = null,
) : Parcelable {

    /**
     * 供 Java 与 Kotlin DSL 使用的样式构建器
     */
    class Builder {
        @ColorInt
        private var cornerColor: Int = DEFAULT_CORNER_COLOR

        @ColorInt
        private var scanLineColor: Int = DEFAULT_SCAN_LINE_COLOR

        @ColorInt
        private var frameBorderColor: Int? = null

        @ColorInt
        private var maskColor: Int = DEFAULT_MASK_COLOR
        private var frameWidthRatio: Float = DEFAULT_FRAME_WIDTH_RATIO
        private var frameVerticalBias: Float = DEFAULT_FRAME_VERTICAL_BIAS
        private var hintText: String? = null

        fun cornerColor(@ColorInt color: Int): Builder = apply {
            cornerColor = color
        }

        fun scanLineColor(@ColorInt color: Int): Builder = apply {
            scanLineColor = color
        }

        fun frameBorderColor(@ColorInt color: Int?): Builder = apply {
            frameBorderColor = color
        }

        fun maskColor(@ColorInt color: Int): Builder = apply {
            maskColor = color
        }

        fun frameWidthRatio(ratio: Float): Builder = apply {
            frameWidthRatio = ratio.coerceIn(MIN_FRAME_RATIO, MAX_FRAME_RATIO)
        }

        fun frameVerticalBias(bias: Float): Builder = apply {
            frameVerticalBias = bias.coerceIn(MIN_VERTICAL_BIAS, MAX_VERTICAL_BIAS)
        }

        fun hintText(text: String?): Builder = apply {
            hintText = text
        }

        fun build(): ScanOverlayStyle = ScanOverlayStyle(
            cornerColor = cornerColor,
            scanLineColor = scanLineColor,
            frameBorderColor = frameBorderColor,
            maskColor = maskColor,
            frameWidthRatio = frameWidthRatio.coerceIn(MIN_FRAME_RATIO, MAX_FRAME_RATIO),
            frameVerticalBias = frameVerticalBias.coerceIn(MIN_VERTICAL_BIAS, MAX_VERTICAL_BIAS),
            hintText = hintText,
        )
    }

    companion object {
        const val DEFAULT_CORNER_COLOR: Int = 0xFF22C55E.toInt()
        const val DEFAULT_SCAN_LINE_COLOR: Int = 0xFF22C55E.toInt()
        const val DEFAULT_MASK_COLOR: Int = 0x80000000.toInt()
        const val DEFAULT_FRAME_WIDTH_RATIO: Float = 0.66f
        const val DEFAULT_FRAME_VERTICAL_BIAS: Float = 0.44f
        const val MIN_FRAME_RATIO: Float = 0.4f
        const val MAX_FRAME_RATIO: Float = 0.9f
        const val MIN_VERTICAL_BIAS: Float = 0.25f
        const val MAX_VERTICAL_BIAS: Float = 0.7f
    }
}
