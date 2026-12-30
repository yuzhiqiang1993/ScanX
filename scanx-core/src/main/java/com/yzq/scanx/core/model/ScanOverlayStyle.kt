package com.yzq.scanx.core.model

import android.os.Parcelable
import androidx.annotation.ColorInt
import kotlinx.parcelize.Parcelize

/**
 * 扫描框与贴附追踪视觉样式配置
 *
 * @property preset 内置视觉预设风格（现代光束、网格扫光、经典边框、iOS 贴附追踪、极简态）
 * @property cornerColor 四角高亮色
 * @property scanLineColor 扫描线/光束主色
 * @property frameBorderColor 取景框细边框颜色，为 null 时不绘制
 * @property maskColor 取景框外半透明遮罩颜色
 * @property trackingBoxColor 实时贴附四角框颜色
 * @property scannedBoxColor 连续扫码下“已扫描去重”条码的贴附框颜色
 * @property markerColor 多码选择呼吸标点底色
 * @property frameWidthRatio 取景框宽度相对视图短边的比例，范围 [0.4f, 0.92f]
 * @property frameAspectRatio 取景框宽高比（width / height），1.0f 为正方形，一维码推荐使用 [BARCODE_ASPECT_RATIO]
 * @property frameVerticalBias 取景框中心垂直位置比例，范围 [0.25f, 0.7f]
 * @property frameCornerRadiusDp 取景框与贴附框圆角半径（dp）
 * @property showTrackingBox 是否在预览画面绘制实时贴附追踪框
 * @property showFocusIndicator 点击对焦时是否展示水波纹指示圈
 * @property hintText 取景框下方提示文案，为 null 时使用默认多语言文案；设为空串则隐藏提示
 */
@Parcelize
data class ScanOverlayStyle(
    val preset: ScanOverlayPreset = ScanOverlayPreset.MODERN_BEAM,
    @param:ColorInt val cornerColor: Int = DEFAULT_CORNER_COLOR,
    @param:ColorInt val scanLineColor: Int = DEFAULT_SCAN_LINE_COLOR,
    @param:ColorInt val frameBorderColor: Int? = null,
    @param:ColorInt val maskColor: Int = DEFAULT_MASK_COLOR,
    @param:ColorInt val trackingBoxColor: Int = DEFAULT_TRACKING_BOX_COLOR,
    @param:ColorInt val scannedBoxColor: Int = DEFAULT_SCANNED_BOX_COLOR,
    @param:ColorInt val markerColor: Int = DEFAULT_CORNER_COLOR,
    val frameWidthRatio: Float = DEFAULT_FRAME_WIDTH_RATIO,
    val frameAspectRatio: Float = DEFAULT_FRAME_ASPECT_RATIO,
    val frameVerticalBias: Float = DEFAULT_FRAME_VERTICAL_BIAS,
    val frameCornerRadiusDp: Float = DEFAULT_CORNER_RADIUS_DP,
    val showTrackingBox: Boolean = true,
    val showFocusIndicator: Boolean = true,
    val hintText: String? = null,
) : Parcelable {

    /**
     * 供 Java 与 Kotlin DSL 使用的样式构建器
     */
    class Builder {
        private var preset: ScanOverlayPreset = ScanOverlayPreset.MODERN_BEAM

        @ColorInt
        private var cornerColor: Int = DEFAULT_CORNER_COLOR

        @ColorInt
        private var scanLineColor: Int = DEFAULT_SCAN_LINE_COLOR

        @ColorInt
        private var frameBorderColor: Int? = null

        @ColorInt
        private var maskColor: Int = DEFAULT_MASK_COLOR

        @ColorInt
        private var trackingBoxColor: Int = DEFAULT_TRACKING_BOX_COLOR

        @ColorInt
        private var scannedBoxColor: Int = DEFAULT_SCANNED_BOX_COLOR

        @ColorInt
        private var markerColor: Int = DEFAULT_CORNER_COLOR
        private var frameWidthRatio: Float = DEFAULT_FRAME_WIDTH_RATIO
        private var frameAspectRatio: Float = DEFAULT_FRAME_ASPECT_RATIO
        private var frameVerticalBias: Float = DEFAULT_FRAME_VERTICAL_BIAS
        private var frameCornerRadiusDp: Float = DEFAULT_CORNER_RADIUS_DP
        private var showTrackingBox: Boolean = true
        private var showFocusIndicator: Boolean = true
        private var hintText: String? = null

        fun preset(preset: ScanOverlayPreset): Builder = apply {
            this.preset = preset
        }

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

        fun trackingBoxColor(@ColorInt color: Int): Builder = apply {
            trackingBoxColor = color
        }

        fun scannedBoxColor(@ColorInt color: Int): Builder = apply {
            scannedBoxColor = color
        }

        fun markerColor(@ColorInt color: Int): Builder = apply {
            markerColor = color
        }

        fun frameWidthRatio(ratio: Float): Builder = apply {
            frameWidthRatio = ratio.coerceIn(MIN_FRAME_RATIO, MAX_FRAME_RATIO)
        }

        fun frameAspectRatio(aspectRatio: Float): Builder = apply {
            frameAspectRatio = aspectRatio.coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
        }

        fun frameVerticalBias(bias: Float): Builder = apply {
            frameVerticalBias = bias.coerceIn(MIN_VERTICAL_BIAS, MAX_VERTICAL_BIAS)
        }

        fun frameCornerRadiusDp(radiusDp: Float): Builder = apply {
            frameCornerRadiusDp = radiusDp.coerceAtLeast(0f)
        }

        fun showTrackingBox(show: Boolean): Builder = apply {
            showTrackingBox = show
        }

        fun showFocusIndicator(show: Boolean): Builder = apply {
            showFocusIndicator = show
        }

        fun hintText(text: String?): Builder = apply {
            hintText = text
        }

        fun build(): ScanOverlayStyle = ScanOverlayStyle(
            preset = preset,
            cornerColor = cornerColor,
            scanLineColor = scanLineColor,
            frameBorderColor = frameBorderColor,
            maskColor = maskColor,
            trackingBoxColor = trackingBoxColor,
            scannedBoxColor = scannedBoxColor,
            markerColor = markerColor,
            frameWidthRatio = frameWidthRatio.coerceIn(MIN_FRAME_RATIO, MAX_FRAME_RATIO),
            frameAspectRatio = frameAspectRatio.coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO),
            frameVerticalBias = frameVerticalBias.coerceIn(MIN_VERTICAL_BIAS, MAX_VERTICAL_BIAS),
            frameCornerRadiusDp = frameCornerRadiusDp.coerceAtLeast(0f),
            showTrackingBox = showTrackingBox,
            showFocusIndicator = showFocusIndicator,
            hintText = hintText,
        )
    }

    companion object {
        const val DEFAULT_CORNER_COLOR: Int = 0xFF22C55E.toInt()
        const val DEFAULT_SCAN_LINE_COLOR: Int = 0xFF22C55E.toInt()
        const val DEFAULT_MASK_COLOR: Int = 0x80000000.toInt()
        const val DEFAULT_TRACKING_BOX_COLOR: Int = 0xFFFACC15.toInt()
        const val DEFAULT_SCANNED_BOX_COLOR: Int = 0xFF94A3B8.toInt()
        const val DEFAULT_FRAME_WIDTH_RATIO: Float = 0.68f
        const val DEFAULT_FRAME_ASPECT_RATIO: Float = 1.0f
        const val BARCODE_ASPECT_RATIO: Float = 2.2f
        const val DEFAULT_FRAME_VERTICAL_BIAS: Float = 0.44f
        const val DEFAULT_CORNER_RADIUS_DP: Float = 16f
        const val MIN_FRAME_RATIO: Float = 0.4f
        const val MAX_FRAME_RATIO: Float = 0.92f
        const val MIN_ASPECT_RATIO: Float = 0.5f
        const val MAX_ASPECT_RATIO: Float = 3.2f
        const val MIN_VERTICAL_BIAS: Float = 0.25f
        const val MAX_VERTICAL_BIAS: Float = 0.7f

        /** 一维码宽矩形取景框快捷预设 */
        @JvmStatic
        fun oneDBarcodePreset(): ScanOverlayStyle = Builder()
            .preset(ScanOverlayPreset.MODERN_BEAM)
            .frameWidthRatio(0.84f)
            .frameAspectRatio(BARCODE_ASPECT_RATIO)
            .build()

        /** iOS 相机沉浸贴附追踪快捷预设 */
        @JvmStatic
        fun iosTrackingPreset(): ScanOverlayStyle = Builder()
            .preset(ScanOverlayPreset.IOS_TRACKING)
            .trackingBoxColor(DEFAULT_TRACKING_BOX_COLOR)
            .showTrackingBox(true)
            .build()

        /** 科技感网格扫描波快捷预设 */
        @JvmStatic
        fun gridScanPreset(): ScanOverlayStyle = Builder()
            .preset(ScanOverlayPreset.GRID_BEAM)
            .build()
    }
}
