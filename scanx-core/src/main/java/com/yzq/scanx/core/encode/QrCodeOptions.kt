package com.yzq.scanx.core.encode

import android.graphics.Bitmap
import android.graphics.Color
import androidx.annotation.ColorInt

/**
 * 二维码生成参数配置
 *
 * @property sizePx 目标宽高（像素），须为正整数
 * @property margin 二维码四周静区（模块数），默认 1 以保证深色背景下也可稳定识别
 * @property errorCorrectionLevel 纠错等级，带 Logo 时建议保持 [QrErrorCorrectionLevel.H]
 * @property foregroundColor 码点前景色
 * @property backgroundColor 背景色
 * @property logo 居中叠加的 Logo 位图，为 null 时生成纯二维码
 * @property logoRatio Logo 宽度相对二维码总宽度的比例，合法范围 [0.05f, 0.3f]
 * @property logoCornerRadiusRatio Logo 背景圆角比例，合法范围 [0f, 0.5f]
 * @property logoPaddingPx Logo 四周白色保护边距（像素）
 */
data class QrCodeOptions(
    val sizePx: Int = DEFAULT_SIZE_PX,
    val margin: Int = DEFAULT_MARGIN,
    val errorCorrectionLevel: QrErrorCorrectionLevel = QrErrorCorrectionLevel.H,
    @param:ColorInt val foregroundColor: Int = Color.BLACK,
    @param:ColorInt val backgroundColor: Int = Color.WHITE,
    val logo: Bitmap? = null,
    val logoRatio: Float = DEFAULT_LOGO_RATIO,
    val logoCornerRadiusRatio: Float = DEFAULT_LOGO_CORNER_RATIO,
    val logoPaddingPx: Int = DEFAULT_LOGO_PADDING_PX,
) {

    /**
     * 供 Java 与 Kotlin 链式构建的配置器
     */
    class Builder {
        private var sizePx: Int = DEFAULT_SIZE_PX
        private var margin: Int = DEFAULT_MARGIN
        private var errorCorrectionLevel: QrErrorCorrectionLevel = QrErrorCorrectionLevel.H

        @ColorInt
        private var foregroundColor: Int = Color.BLACK

        @ColorInt
        private var backgroundColor: Int = Color.WHITE
        private var logo: Bitmap? = null
        private var logoRatio: Float = DEFAULT_LOGO_RATIO
        private var logoCornerRadiusRatio: Float = DEFAULT_LOGO_CORNER_RATIO
        private var logoPaddingPx: Int = DEFAULT_LOGO_PADDING_PX

        fun sizePx(size: Int): Builder = apply {
            sizePx = size
        }

        fun margin(margin: Int): Builder = apply {
            this.margin = margin
        }

        fun errorCorrectionLevel(level: QrErrorCorrectionLevel): Builder = apply {
            errorCorrectionLevel = level
        }

        fun foregroundColor(@ColorInt color: Int): Builder = apply {
            foregroundColor = color
        }

        fun backgroundColor(@ColorInt color: Int): Builder = apply {
            backgroundColor = color
        }

        fun logo(logo: Bitmap?): Builder = apply {
            this.logo = logo
        }

        fun logoRatio(ratio: Float): Builder = apply {
            logoRatio = ratio
        }

        fun logoCornerRadiusRatio(ratio: Float): Builder = apply {
            logoCornerRadiusRatio = ratio
        }

        fun logoPaddingPx(paddingPx: Int): Builder = apply {
            logoPaddingPx = paddingPx
        }

        fun build(): QrCodeOptions = QrCodeOptions(
            sizePx = sizePx,
            margin = margin,
            errorCorrectionLevel = errorCorrectionLevel,
            foregroundColor = foregroundColor,
            backgroundColor = backgroundColor,
            logo = logo,
            logoRatio = logoRatio,
            logoCornerRadiusRatio = logoCornerRadiusRatio,
            logoPaddingPx = logoPaddingPx,
        )
    }

    companion object {
        const val DEFAULT_SIZE_PX: Int = 512
        const val DEFAULT_MARGIN: Int = 1
        const val DEFAULT_LOGO_RATIO: Float = 0.2f
        const val DEFAULT_LOGO_CORNER_RATIO: Float = 0.16f
        const val DEFAULT_LOGO_PADDING_PX: Int = 6
        const val MIN_LOGO_RATIO: Float = 0.05f
        const val MAX_LOGO_RATIO: Float = 0.3f
    }
}
