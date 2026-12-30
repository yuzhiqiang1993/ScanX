package com.yzq.zxing.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.core.view.isVisible
import com.yzq.zxing.core.model.NormalizedRect
import com.yzq.zxing.core.model.ScanOverlayStyle

/**
 * 现代扫描取景框视图
 *
 * 特性：
 * - 自动按视图尺寸计算取景框并暴露归一化 ROI，消除与预览分辨率的坐标偏差；
 * - 动画严格跟随视图可见性与依附状态启停，仅局部刷新取景框区域，避免退后台空耗。
 */
class ScanOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private var style: ScanOverlayStyle = ScanOverlayStyle()
    private val framingRect = RectF()
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scanLinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var scanLineProgress: Float = 0f
    private var scanAnimator: ValueAnimator? = null
    private var isAnimationEnabled: Boolean = true
    private var resolvedHintText: String = context.getString(R.string.zxing_scan_hint)

    init {
        applyPaints()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recalculateFramingRect(w, h)
        updateScanLineShader()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isVisible && isAnimationEnabled) {
            startAnimator()
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimator()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow && isAnimationEnabled) {
            startAnimator()
        } else {
            stopAnimator()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (framingRect.isEmpty) {
            return
        }
        drawMask(canvas)
        drawBorder(canvas)
        drawCorners(canvas)
        drawScanLine(canvas)
        drawHintText(canvas)
    }

    /** 更新扫描框样式并触发重绘 */
    fun setOverlayStyle(overlayStyle: ScanOverlayStyle) {
        style = overlayStyle
        resolvedHintText = overlayStyle.hintText ?: context.getString(R.string.zxing_scan_hint)
        applyPaints()
        recalculateFramingRect(width, height)
        updateScanLineShader()
        invalidate()
    }

    /** 暂停扫描线动画 */
    fun pauseAnimation() {
        isAnimationEnabled = false
        stopAnimator()
    }

    /** 恢复扫描线动画 */
    fun resumeAnimation() {
        isAnimationEnabled = true
        if (isAttachedToWindow && isVisible) {
            startAnimator()
        }
    }

    /**
     * 获取当前取景框在视图坐标系中的归一化矩形 [0f, 1f]，供 CameraX 分析器精准裁剪 ROI
     */
    fun getFramingRectNormalized(): NormalizedRect {
        if (width <= 0 || height <= 0 || framingRect.isEmpty) {
            return NormalizedRect.FULL
        }
        return NormalizedRect(
            left = (framingRect.left / width.toFloat()).coerceIn(0f, 1f),
            top = (framingRect.top / height.toFloat()).coerceIn(0f, 1f),
            right = (framingRect.right / width.toFloat()).coerceIn(0f, 1f),
            bottom = (framingRect.bottom / height.toFloat()).coerceIn(0f, 1f),
        )
    }

    private fun applyPaints() {
        maskPaint.color = style.maskColor
        maskPaint.style = Paint.Style.FILL

        cornerPaint.color = style.cornerColor
        cornerPaint.style = Paint.Style.STROKE
        cornerPaint.strokeWidth = dpToPx(CORNER_STROKE_DP)
        cornerPaint.strokeCap = Paint.Cap.ROUND
        cornerPaint.strokeJoin = Paint.Join.ROUND

        borderPaint.style = Paint.Style.STROKE
        borderPaint.strokeWidth = dpToPx(BORDER_STROKE_DP)
        borderPaint.color = style.frameBorderColor ?: Color.TRANSPARENT

        scanLinePaint.style = Paint.Style.FILL

        hintPaint.color = HINT_TEXT_COLOR
        hintPaint.textAlign = Paint.Align.CENTER
        hintPaint.textSize = spToPx(HINT_TEXT_SP)
    }

    private fun recalculateFramingRect(viewWidth: Int, viewHeight: Int) {
        if (viewWidth <= 0 || viewHeight <= 0) {
            framingRect.setEmpty()
            return
        }
        val ratio = style.frameWidthRatio.coerceIn(
            ScanOverlayStyle.MIN_FRAME_RATIO,
            ScanOverlayStyle.MAX_FRAME_RATIO,
        )
        val side = (minOf(viewWidth, viewHeight) * ratio).coerceAtLeast(dpToPx(MIN_FRAME_SIDE_DP))
        val bias = style.frameVerticalBias.coerceIn(
            ScanOverlayStyle.MIN_VERTICAL_BIAS,
            ScanOverlayStyle.MAX_VERTICAL_BIAS,
        )
        val left = (viewWidth - side) / 2f
        val top = (viewHeight * bias - side / 2f).coerceIn(0f, (viewHeight - side).coerceAtLeast(0f))
        framingRect.set(left, top, left + side, top + side)
    }

    private fun updateScanLineShader() {
        if (framingRect.isEmpty) {
            return
        }
        val transparentColor = Color.argb(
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
            intArrayOf(transparentColor, style.scanLineColor, transparentColor),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun drawMask(canvas: Canvas) {
        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        canvas.drawRect(0f, 0f, viewWidth, framingRect.top, maskPaint)
        canvas.drawRect(0f, framingRect.top, framingRect.left, framingRect.bottom, maskPaint)
        canvas.drawRect(framingRect.right, framingRect.top, viewWidth, framingRect.bottom, maskPaint)
        canvas.drawRect(0f, framingRect.bottom, viewWidth, viewHeight, maskPaint)
    }

    private fun drawBorder(canvas: Canvas) {
        if (style.frameBorderColor != null) {
            canvas.drawRect(framingRect, borderPaint)
        }
    }

    private fun drawCorners(canvas: Canvas) {
        val cornerLength = (framingRect.width() * CORNER_LENGTH_RATIO).coerceAtLeast(dpToPx(MIN_CORNER_DP))
        val l = framingRect.left
        val t = framingRect.top
        val r = framingRect.right
        val b = framingRect.bottom

        // 左上
        canvas.drawLine(l, t, l + cornerLength, t, cornerPaint)
        canvas.drawLine(l, t, l, t + cornerLength, cornerPaint)
        // 右上
        canvas.drawLine(r - cornerLength, t, r, t, cornerPaint)
        canvas.drawLine(r, t, r, t + cornerLength, cornerPaint)
        // 左下
        canvas.drawLine(l, b - cornerLength, l, b, cornerPaint)
        canvas.drawLine(l, b, l + cornerLength, b, cornerPaint)
        // 右下
        canvas.drawLine(r - cornerLength, b, r, b, cornerPaint)
        canvas.drawLine(r, b - cornerLength, r, b, cornerPaint)
    }

    private fun drawScanLine(canvas: Canvas) {
        val lineHeight = dpToPx(SCAN_LINE_HEIGHT_DP)
        val travel = (framingRect.height() - lineHeight).coerceAtLeast(0f)
        val top = framingRect.top + travel * scanLineProgress
        canvas.drawRoundRect(
            framingRect.left + dpToPx(SCAN_LINE_INSET_DP),
            top,
            framingRect.right - dpToPx(SCAN_LINE_INSET_DP),
            top + lineHeight,
            lineHeight / 2f,
            lineHeight / 2f,
            scanLinePaint,
        )
    }

    private fun drawHintText(canvas: Canvas) {
        if (resolvedHintText.isBlank()) {
            return
        }
        val textY = framingRect.bottom + dpToPx(HINT_TOP_MARGIN_DP) - hintPaint.ascent()
        if (textY < height) {
            canvas.drawText(resolvedHintText, width / 2f, textY, hintPaint)
        }
    }

    private fun startAnimator() {
        if (scanAnimator?.isRunning == true) {
            return
        }
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SCAN_CYCLE_MS
            interpolator = AccelerateDecelerateInterpolator()
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { valueAnimator ->
                scanLineProgress = (valueAnimator.animatedValue as? Float) ?: 0f
                invalidate()
            }
        }
        scanAnimator = animator
        animator.start()
    }

    private fun stopAnimator() {
        scanAnimator?.cancel()
        scanAnimator = null
    }

    private fun dpToPx(dp: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics)
    }

    private fun spToPx(sp: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)
    }

    companion object {
        private const val CORNER_STROKE_DP = 3.5f
        private const val BORDER_STROKE_DP = 1f
        private const val CORNER_LENGTH_RATIO = 0.09f
        private const val MIN_CORNER_DP = 18f
        private const val MIN_FRAME_SIDE_DP = 160f
        private const val SCAN_LINE_HEIGHT_DP = 2.5f
        private const val SCAN_LINE_INSET_DP = 10f
        private const val HINT_TOP_MARGIN_DP = 20f
        private const val HINT_TEXT_SP = 13f
        private const val HINT_TEXT_COLOR = 0xE6FFFFFF.toInt()
        private const val SCAN_CYCLE_MS = 2200L
    }
}
