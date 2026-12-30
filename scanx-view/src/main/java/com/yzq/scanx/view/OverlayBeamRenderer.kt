package com.yzq.scanx.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.TypedValue
import androidx.core.graphics.withClip
import com.yzq.scanx.core.model.ScanOverlayStyle

/**
 * 扫描覆盖层的扫光与网格波渲染器（现代光束、科技感网格扫光、经典激光线）
 *
 * 复用内部 [Paint] 与 [Path]，避免帧动画期间产生额外内存分配。
 */
internal class OverlayBeamRenderer(
    private val context: Context,
) {

    private val beamClipPath = Path()
    private val gridPath = Path()
    private val scanLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val scanTailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpToPx(GRID_STROKE_DP)
    }

    /** 根据最新取景框水平边界更新横向渐变扫描线着色器 */
    fun updateLineShader(framingRect: RectF, style: ScanOverlayStyle) {
        if (framingRect.isEmpty) {
            return
        }
        val transparent = Color.argb(
            0,
            Color.red(style.scanLineColor),
            Color.green(style.scanLineColor),
            Color.blue(style.scanLineColor),
        )
        scanLinePaint.shader = LinearGradient(
            framingRect.left,
            0f,
            framingRect.right,
            0f,
            intArrayOf(transparent, style.scanLineColor, transparent),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    /** 绘制现代柔和拖尾扫描光束 */
    fun drawModernBeam(
        canvas: Canvas,
        framingRect: RectF,
        style: ScanOverlayStyle,
        progress: Float,
    ) {
        val inset = dpToPx(SCAN_LINE_INSET_DP)
        val lineHeight = dpToPx(SCAN_LINE_HEIGHT_DP)
        val tailHeight = (framingRect.height() * MODERN_TAIL_RATIO)
            .coerceIn(dpToPx(MIN_TAIL_DP), dpToPx(MAX_TAIL_DP))
        val travel = (framingRect.height() - lineHeight - dpToPx(TRAVEL_MARGIN_DP)).coerceAtLeast(0f)
        val y = framingRect.top + dpToPx(TRAVEL_PADDING_TOP_DP) + travel * progress
        val beamTailTop = (y - tailHeight).coerceAtLeast(framingRect.top)

        prepareClipPath(framingRect, style)
        scanTailPaint.shader = createVerticalFadeShader(beamTailTop, y, style.scanLineColor, MODERN_TAIL_ALPHA)

        canvas.withClip(beamClipPath) {
            drawRect(framingRect.left + inset, beamTailTop, framingRect.right - inset, y, scanTailPaint)
            drawBeamBar(this, framingRect, inset, y, lineHeight)
        }
    }

    /** 绘制类支付宝风格的渐变网格扫描波 */
    fun drawGridBeam(
        canvas: Canvas,
        framingRect: RectF,
        style: ScanOverlayStyle,
        progress: Float,
    ) {
        val inset = dpToPx(GRID_INSET_DP)
        val lineHeight = dpToPx(SCAN_LINE_HEIGHT_DP)
        val bandHeight = (framingRect.height() * GRID_BAND_RATIO)
            .coerceIn(dpToPx(MIN_GRID_BAND_DP), dpToPx(MAX_GRID_BAND_DP))
        val travel = (framingRect.height() - lineHeight - dpToPx(TRAVEL_MARGIN_DP)).coerceAtLeast(0f)
        val y = framingRect.top + dpToPx(TRAVEL_PADDING_TOP_DP) + travel * progress
        val bandTop = (y - bandHeight).coerceAtLeast(framingRect.top)

        prepareClipPath(framingRect, style)
        scanTailPaint.shader = createVerticalFadeShader(bandTop, y, style.scanLineColor, GRID_FILL_ALPHA)
        gridPaint.shader = createVerticalFadeShader(bandTop, y, style.scanLineColor, GRID_LINE_ALPHA)
        buildGridPath(framingRect.left + inset, bandTop, framingRect.right - inset, y)

        canvas.withClip(beamClipPath) {
            drawRect(framingRect.left + inset, bandTop, framingRect.right - inset, y, scanTailPaint)
            drawPath(gridPath, gridPaint)
            drawBeamBar(this, framingRect, inset, y, lineHeight)
        }
    }

    /** 绘制经典单道激光扫线 */
    fun drawClassicLine(
        canvas: Canvas,
        framingRect: RectF,
        progress: Float,
    ) {
        val inset = dpToPx(SCAN_LINE_INSET_DP)
        val lineHeight = dpToPx(SCAN_LINE_HEIGHT_DP)
        val travel = (framingRect.height() - lineHeight).coerceAtLeast(0f)
        val y = framingRect.top + travel * progress
        drawBeamBar(canvas, framingRect, inset, y, lineHeight)
    }

    private fun prepareClipPath(framingRect: RectF, style: ScanOverlayStyle) {
        val clipRadius = dpToPx(style.frameCornerRadiusDp)
            .coerceAtMost(minOf(framingRect.width(), framingRect.height()) * 0.25f)
        beamClipPath.reset()
        beamClipPath.addRoundRect(framingRect, clipRadius, clipRadius, Path.Direction.CW)
    }

    private fun buildGridPath(left: Float, top: Float, right: Float, bottom: Float) {
        gridPath.reset()
        if (right <= left || bottom <= top) {
            return
        }
        val step = dpToPx(GRID_CELL_DP).coerceAtLeast(1f)
        var x = left + step
        while (x < right) {
            gridPath.moveTo(x, top)
            gridPath.lineTo(x, bottom)
            x += step
        }
        var rowY = bottom - step
        while (rowY > top) {
            gridPath.moveTo(left, rowY)
            gridPath.lineTo(right, rowY)
            rowY -= step
        }
    }

    private fun createVerticalFadeShader(top: Float, bottom: Float, baseColor: Int, endAlpha: Int): LinearGradient {
        val r = Color.red(baseColor)
        val g = Color.green(baseColor)
        val b = Color.blue(baseColor)
        return LinearGradient(
            0f,
            top,
            0f,
            bottom,
            intArrayOf(Color.argb(0, r, g, b), Color.argb(endAlpha, r, g, b)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun drawBeamBar(canvas: Canvas, framingRect: RectF, inset: Float, y: Float, lineHeight: Float) {
        canvas.drawRoundRect(
            framingRect.left + inset,
            y,
            framingRect.right - inset,
            y + lineHeight,
            lineHeight / 2f,
            lineHeight / 2f,
            scanLinePaint,
        )
    }

    private fun dpToPx(dp: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.resources.displayMetrics)
    }

    companion object {
        private const val SCAN_LINE_HEIGHT_DP = 2.6f
        private const val SCAN_LINE_INSET_DP = 10f
        private const val GRID_INSET_DP = 4f
        private const val GRID_CELL_DP = 14f
        private const val GRID_STROKE_DP = 1.0f
        private const val TRAVEL_MARGIN_DP = 12f
        private const val TRAVEL_PADDING_TOP_DP = 6f
        private const val MODERN_TAIL_RATIO = 0.16f
        private const val MIN_TAIL_DP = 24f
        private const val MAX_TAIL_DP = 52f
        private const val GRID_BAND_RATIO = 0.30f
        private const val MIN_GRID_BAND_DP = 56f
        private const val MAX_GRID_BAND_DP = 112f
        private const val MODERN_TAIL_ALPHA = 90
        private const val GRID_FILL_ALPHA = 48
        private const val GRID_LINE_ALPHA = 150
    }
}
