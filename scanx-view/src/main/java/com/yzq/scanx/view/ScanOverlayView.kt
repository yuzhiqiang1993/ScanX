package com.yzq.scanx.view

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.core.graphics.withClip
import androidx.core.view.isVisible
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.NormalizedRect
import com.yzq.scanx.core.model.ScanInteractionMode
import com.yzq.scanx.core.model.ScanOverlayPreset
import com.yzq.scanx.core.model.ScanOverlayStyle
import com.yzq.scanx.core.model.TrackedBarcode

/**
 * 现代扫描取景与交互覆盖层（实现 [ScannerOverlay] 协议）
 *
 * 内置 4 套预设视觉（现代渐变光束、经典边框、iOS 贴附追踪、极简态），支持一维码宽矩形取景框、
 * 平滑贴附四角框、iOS 悬浮胶囊点击确认、多码冻结呼吸标点选择与点击对焦指示圈。
 */
class ScanOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr), ScannerOverlay {

    private var style: ScanOverlayStyle = ScanOverlayStyle()
    private val framingRect = RectF()
    private val maskPath = Path()
    private val cornerPath = Path()
    private val beamClipPath = Path()

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scanLinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scanTailPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val trackingRenderer = OverlayTrackingRenderer(context)

    private var scanLineProgress: Float = 0f
    private var scanAnimator: ValueAnimator? = null
    private var isAnimationEnabled: Boolean = true
    private var resolvedHintText: String = context.getString(R.string.scanx_scan_hint)

    private var onBarcodeTapListener: ((BarcodeData) -> Unit)? = null
    private var onMultiSelectCallback: ((BarcodeData) -> Unit)? = null
    private var onMultiRescanCallback: (() -> Unit)? = null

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

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) {
            return trackingRenderer.isFrozen() ||
                trackingRenderer.hitTestBarcode(event.x, event.y) != null
        }
        if (trackingRenderer.isFrozen()) {
            val selected = trackingRenderer.hitTestBarcode(event.x, event.y)
            if (selected != null) {
                onMultiSelectCallback?.invoke(selected)
                return true
            }
            if (trackingRenderer.hitTestRescanButton(event.x, event.y)) {
                onMultiRescanCallback?.invoke()
                return true
            }
            return true
        }
        val tappedBarcode = trackingRenderer.hitTestBarcode(event.x, event.y)
        if (tappedBarcode != null) {
            onBarcodeTapListener?.invoke(tappedBarcode)
            return true
        }
        return false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f) {
            return
        }

        if (!trackingRenderer.isFrozen()) {
            drawBasePreset(canvas)
        }
        trackingRenderer.draw(canvas, viewWidth, viewHeight, scanLineProgress)
        if (trackingRenderer.hasActiveEffects() && scanAnimator?.isRunning != true) {
            postInvalidateOnAnimation()
        }
    }

    override fun setOverlayStyle(style: ScanOverlayStyle) {
        this.style = style
        resolvedHintText = resolveHintText(style)
        trackingRenderer.updateStyle(style)
        applyPaints()
        recalculateFramingRect(width, height)
        updateScanLineShader()
        invalidate()
    }

    override fun getFramingRectNormalized(): NormalizedRect {
        if (width <= 0 || height <= 0 || framingRect.isEmpty) {
            return NormalizedRect.FULL
        }
        if (style.preset == ScanOverlayPreset.IOS_TRACKING || style.preset == ScanOverlayPreset.MINIMAL) {
            return NormalizedRect.FULL
        }
        return NormalizedRect(
            left = (framingRect.left / width.toFloat()).coerceIn(0f, 1f),
            top = (framingRect.top / height.toFloat()).coerceIn(0f, 1f),
            right = (framingRect.right / width.toFloat()).coerceIn(0f, 1f),
            bottom = (framingRect.bottom / height.toFloat()).coerceIn(0f, 1f),
        )
    }

    override fun onTrackedBarcodesUpdated(
        barcodes: List<TrackedBarcode>,
        interactionMode: ScanInteractionMode,
    ) {
        trackingRenderer.updateTracked(barcodes, interactionMode)
        invalidate()
    }

    override fun onSingleCodeConfirmed(barcode: TrackedBarcode) {
        trackingRenderer.setConfirmed(barcode)
        invalidate()
    }

    override fun onMultiBarcodesFrozen(
        barcodes: List<TrackedBarcode>,
        onSelect: (BarcodeData) -> Unit,
        onRescan: () -> Unit,
    ) {
        onMultiSelectCallback = onSelect
        onMultiRescanCallback = onRescan
        trackingRenderer.setFrozen(barcodes)
        startAnimator()
        invalidate()
    }

    override fun onClearFrozenSelection() {
        onMultiSelectCallback = null
        onMultiRescanCallback = null
        trackingRenderer.clearFrozen()
        invalidate()
    }

    override fun onFocusIndicatorTriggered(x: Float, y: Float) {
        trackingRenderer.triggerFocus(x, y)
        invalidate()
    }

    override fun setOnBarcodeTapListener(listener: ((BarcodeData) -> Unit)?) {
        onBarcodeTapListener = listener
    }

    override fun pauseAnimation() {
        isAnimationEnabled = false
        if (!trackingRenderer.isFrozen()) {
            stopAnimator()
        }
    }

    override fun resumeAnimation() {
        isAnimationEnabled = true
        if (isAttachedToWindow && isVisible) {
            startAnimator()
        }
    }

    private fun drawBasePreset(canvas: Canvas) {
        when (style.preset) {
            ScanOverlayPreset.MODERN_BEAM -> {
                if (!framingRect.isEmpty) {
                    drawRoundedMask(canvas)
                    drawRoundedBorder(canvas)
                    drawRoundedCorners(canvas)
                    drawModernBeam(canvas)
                    drawHintText(canvas, framingRect.bottom + dpToPx(HINT_TOP_MARGIN_DP))
                }
            }

            ScanOverlayPreset.CLASSIC_FRAME -> {
                if (!framingRect.isEmpty) {
                    drawRoundedMask(canvas)
                    drawRoundedBorder(canvas)
                    drawRoundedCorners(canvas)
                    drawClassicLine(canvas)
                    drawHintText(canvas, framingRect.bottom + dpToPx(HINT_TOP_MARGIN_DP))
                }
            }

            ScanOverlayPreset.IOS_TRACKING -> {
                drawHintText(canvas, height * 0.72f)
            }

            ScanOverlayPreset.MINIMAL -> Unit
        }
    }

    private fun drawRoundedMask(canvas: Canvas) {
        canvas.drawPath(maskPath, maskPaint)
    }

    private fun drawRoundedBorder(canvas: Canvas) {
        val borderColor = style.frameBorderColor
        if (borderColor != null) {
            val radius = dpToPx(style.frameCornerRadiusDp)
            canvas.drawRoundRect(framingRect, radius, radius, borderPaint)
        }
    }

    private fun drawRoundedCorners(canvas: Canvas) {
        canvas.drawPath(cornerPath, cornerPaint)
    }

    private fun drawModernBeam(canvas: Canvas) {
        val inset = dpToPx(SCAN_LINE_INSET_DP)
        val lineHeight = dpToPx(SCAN_LINE_HEIGHT_DP)
        val tailHeight = (framingRect.height() * 0.16f).coerceIn(dpToPx(24f), dpToPx(52f))
        val travel = (framingRect.height() - lineHeight - dpToPx(12f)).coerceAtLeast(0f)
        val y = framingRect.top + dpToPx(6f) + travel * scanLineProgress

        val clipRadius = dpToPx(style.frameCornerRadiusDp)
        beamClipPath.reset()
        beamClipPath.addRoundRect(framingRect, clipRadius, clipRadius, Path.Direction.CW)

        val beamTailTop = (y - tailHeight).coerceAtLeast(framingRect.top)
        val baseColor = style.scanLineColor
        val r = Color.red(baseColor)
        val g = Color.green(baseColor)
        val b = Color.blue(baseColor)
        scanTailPaint.shader = LinearGradient(
            0f,
            beamTailTop,
            0f,
            y,
            intArrayOf(Color.argb(0, r, g, b), Color.argb(90, r, g, b)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.withClip(beamClipPath) {
            drawRect(framingRect.left + inset, beamTailTop, framingRect.right - inset, y, scanTailPaint)
            drawRoundRect(
                framingRect.left + inset,
                y,
                framingRect.right - inset,
                y + lineHeight,
                lineHeight / 2f,
                lineHeight / 2f,
                scanLinePaint,
            )
        }
    }

    private fun drawClassicLine(canvas: Canvas) {
        val inset = dpToPx(SCAN_LINE_INSET_DP)
        val lineHeight = dpToPx(SCAN_LINE_HEIGHT_DP)
        val travel = (framingRect.height() - lineHeight).coerceAtLeast(0f)
        val y = framingRect.top + travel * scanLineProgress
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

    private fun drawHintText(canvas: Canvas, baselineTopY: Float) {
        if (resolvedHintText.isBlank()) {
            return
        }
        val textY = baselineTopY - hintPaint.ascent()
        if (textY < height - dpToPx(88f)) {
            canvas.drawText(resolvedHintText, width / 2f, textY, hintPaint)
        }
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
        scanTailPaint.style = Paint.Style.FILL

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
        val aspect = style.frameAspectRatio.coerceIn(
            ScanOverlayStyle.MIN_ASPECT_RATIO,
            ScanOverlayStyle.MAX_ASPECT_RATIO,
        )
        val minDim = minOf(viewWidth, viewHeight).toFloat()
        val frameWidth = (minDim * ratio).coerceAtLeast(dpToPx(MIN_FRAME_SIDE_DP))
        val frameHeight = (frameWidth / aspect).coerceIn(dpToPx(110f), viewHeight * 0.65f)
        val bias = style.frameVerticalBias.coerceIn(
            ScanOverlayStyle.MIN_VERTICAL_BIAS,
            ScanOverlayStyle.MAX_VERTICAL_BIAS,
        )
        val left = (viewWidth - frameWidth) / 2f
        val top = (viewHeight * bias - frameHeight / 2f)
            .coerceIn(dpToPx(64f), (viewHeight - frameHeight - dpToPx(64f)).coerceAtLeast(0f))
        framingRect.set(left, top, left + frameWidth, top + frameHeight)
        rebuildStaticPaths(viewWidth.toFloat(), viewHeight.toFloat())
    }

    private fun rebuildStaticPaths(viewWidth: Float, viewHeight: Float) {
        val radius = dpToPx(style.frameCornerRadiusDp)
            .coerceAtMost(minOf(framingRect.width(), framingRect.height()) * 0.25f)

        maskPath.reset()
        maskPath.fillType = Path.FillType.EVEN_ODD
        maskPath.addRect(0f, 0f, viewWidth, viewHeight, Path.Direction.CW)
        maskPath.addRoundRect(framingRect, radius, radius, Path.Direction.CW)

        val cornerLen = (minOf(framingRect.width(), framingRect.height()) * CORNER_LENGTH_RATIO)
            .coerceIn(dpToPx(MIN_CORNER_DP), dpToPx(MAX_CORNER_DP))
        val l = framingRect.left
        val t = framingRect.top
        val r = framingRect.right
        val b = framingRect.bottom

        cornerPath.reset()
        // 左上圆弧角
        cornerPath.moveTo(l, t + cornerLen)
        cornerPath.lineTo(l, t + radius)
        cornerPath.quadTo(l, t, l + radius, t)
        cornerPath.lineTo(l + cornerLen, t)
        // 右上圆弧角
        cornerPath.moveTo(r - cornerLen, t)
        cornerPath.lineTo(r - radius, t)
        cornerPath.quadTo(r, t, r, t + radius)
        cornerPath.lineTo(r, t + cornerLen)
        // 右下圆弧角
        cornerPath.moveTo(r, b - cornerLen)
        cornerPath.lineTo(r, b - radius)
        cornerPath.quadTo(r, b, r - radius, b)
        cornerPath.lineTo(r - cornerLen, b)
        // 左下圆弧角
        cornerPath.moveTo(l + cornerLen, b)
        cornerPath.lineTo(l + radius, b)
        cornerPath.quadTo(l, b, l, b - radius)
        cornerPath.lineTo(l, b - cornerLen)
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

    private fun resolveHintText(overlayStyle: ScanOverlayStyle): String {
        val explicit = overlayStyle.hintText
        if (explicit != null) {
            return explicit
        }
        return if (overlayStyle.preset == ScanOverlayPreset.IOS_TRACKING) {
            context.getString(R.string.scanx_ios_tracking_hint)
        } else {
            context.getString(R.string.scanx_scan_hint)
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
        private const val CORNER_LENGTH_RATIO = 0.14f
        private const val MIN_CORNER_DP = 18f
        private const val MAX_CORNER_DP = 32f
        private const val MIN_FRAME_SIDE_DP = 160f
        private const val SCAN_LINE_HEIGHT_DP = 2.6f
        private const val SCAN_LINE_INSET_DP = 10f
        private const val HINT_TOP_MARGIN_DP = 22f
        private const val HINT_TEXT_SP = 13f
        private const val HINT_TEXT_COLOR = 0xE6FFFFFF.toInt()
        private const val SCAN_CYCLE_MS = 2100L
    }
}
