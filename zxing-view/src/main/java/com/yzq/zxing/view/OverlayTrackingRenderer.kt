package com.yzq.zxing.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.TypedValue
import com.yzq.zxing.core.decoder.BarcodeContentParser
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.ScanInteractionMode
import com.yzq.zxing.core.model.ScanOverlayStyle
import com.yzq.zxing.core.model.TrackedBarcode
import kotlin.math.hypot

/**
 * 扫描覆盖层的动态交互渲染器（平滑贴附四角框、iOS 内容胶囊、多码冻结呼吸标点、对焦指示圈）
 */
internal class OverlayTrackingRenderer(
    private val context: Context,
) {

    private val trackingPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val capsuleBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val capsuleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markerPulsePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markerStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frozenMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rescanBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rescanTextPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val smoothedRects = LinkedHashMap<String, RectF>()
    private val tapTargets = ArrayList<TapTarget>()

    private var trackedBarcodes: List<TrackedBarcode> = emptyList()
    private var interactionMode: ScanInteractionMode = ScanInteractionMode.AUTO_RETURN
    private var frozenBarcodes: List<TrackedBarcode> = emptyList()
    private var confirmedBarcode: TrackedBarcode? = null
    private var confirmedAtMs: Long = 0L

    private var focusX: Float = 0f
    private var focusY: Float = 0f
    private var focusTriggeredAtMs: Long = 0L

    private var rescanButtonRect: RectF = RectF()
    private var style: ScanOverlayStyle = ScanOverlayStyle()

    init {
        initPaints()
    }

    fun updateStyle(overlayStyle: ScanOverlayStyle) {
        style = overlayStyle
        initPaints()
    }

    fun updateTracked(barcodes: List<TrackedBarcode>, mode: ScanInteractionMode) {
        trackedBarcodes = barcodes
        interactionMode = mode
        if (barcodes.isEmpty()) {
            smoothedRects.clear()
            tapTargets.clear()
            return
        }
        val activeKeys = HashSet<String>(barcodes.size)
        for (barcode in barcodes) {
            val key = stableKey(barcode)
            activeKeys.add(key)
            val existing = smoothedRects[key]
            if (existing == null) {
                smoothedRects[key] = RectF(barcode.boundingBox)
            } else {
                existing.set(
                    lerp(existing.left, barcode.boundingBox.left),
                    lerp(existing.top, barcode.boundingBox.top),
                    lerp(existing.right, barcode.boundingBox.right),
                    lerp(existing.bottom, barcode.boundingBox.bottom),
                )
            }
        }
        smoothedRects.keys.retainAll(activeKeys)
    }

    fun setConfirmed(barcode: TrackedBarcode) {
        confirmedBarcode = barcode
        confirmedAtMs = SystemClock.elapsedRealtime()
    }

    fun setFrozen(barcodes: List<TrackedBarcode>) {
        frozenBarcodes = barcodes
        confirmedBarcode = null
    }

    fun clearFrozen() {
        frozenBarcodes = emptyList()
        rescanButtonRect.setEmpty()
    }

    fun isFrozen(): Boolean = frozenBarcodes.isNotEmpty()

    fun triggerFocus(x: Float, y: Float) {
        focusX = x
        focusY = y
        focusTriggeredAtMs = SystemClock.elapsedRealtime()
    }

    /** 检查是否仍有需要持续驱动重绘的过渡动画（对焦圈、单码确认、多码呼吸） */
    fun hasActiveEffects(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (frozenBarcodes.isNotEmpty() || trackedBarcodes.isNotEmpty()) {
            return true
        }
        if (confirmedBarcode != null && (now - confirmedAtMs) < CONFIRM_EFFECT_MS) {
            return true
        }
        return focusTriggeredAtMs > 0L && (now - focusTriggeredAtMs) < FOCUS_EFFECT_MS
    }

    fun draw(canvas: Canvas, viewWidth: Float, viewHeight: Float, pulsePhase: Float) {
        tapTargets.clear()
        if (frozenBarcodes.isNotEmpty()) {
            drawFrozenMultiSelection(canvas, viewWidth, viewHeight, pulsePhase)
            return
        }
        if (style.showTrackingBox && trackedBarcodes.isNotEmpty()) {
            drawLiveTrackingBoxes(canvas, viewWidth, viewHeight)
        }
        drawConfirmedDotIfActive(canvas)
        if (style.showFocusIndicator) {
            drawFocusIndicatorIfActive(canvas)
        }
    }

    /** 查找点击命中的条码（多码冻结态优先匹配标点，贴附确认态匹配框体与悬浮胶囊） */
    fun hitTestBarcode(x: Float, y: Float): BarcodeData? {
        if (frozenBarcodes.isNotEmpty()) {
            val hitRadius = dpToPx(MARKER_HIT_RADIUS_DP)
            var nearest: BarcodeData? = null
            var nearestDist = Float.MAX_VALUE
            for (barcode in frozenBarcodes) {
                val dist = hypot((x - barcode.markerX).toDouble(), (y - barcode.markerY).toDouble()).toFloat()
                if (dist <= hitRadius && dist < nearestDist) {
                    nearestDist = dist
                    nearest = barcode.data
                }
            }
            return nearest
        }
        if (interactionMode == ScanInteractionMode.TAP_TO_CONFIRM) {
            for (target in tapTargets) {
                if (target.bounds.contains(x, y)) {
                    return target.data
                }
            }
        }
        return null
    }

    fun hitTestRescanButton(x: Float, y: Float): Boolean {
        return !rescanButtonRect.isEmpty && rescanButtonRect.contains(x, y)
    }

    private fun drawLiveTrackingBoxes(canvas: Canvas, viewWidth: Float, viewHeight: Float) {
        for ((index, barcode) in trackedBarcodes.withIndex()) {
            val rect = smoothedRects[stableKey(barcode)] ?: barcode.boundingBox
            val boxColor = if (barcode.isAlreadyScanned) {
                style.scannedBoxColor
            } else {
                style.trackingBoxColor
            }
            drawTrackingBrackets(canvas, rect, boxColor)

            if (interactionMode == ScanInteractionMode.TAP_TO_CONFIRM) {
                val padded = RectF(rect).apply {
                    inset(-dpToPx(8f), -dpToPx(8f))
                }
                tapTargets.add(TapTarget(padded, barcode.data))
                if (index == 0) {
                    val capsuleRect = drawActionCapsule(canvas, rect, barcode.data, viewWidth, viewHeight)
                    tapTargets.add(TapTarget(capsuleRect, barcode.data))
                }
            }
        }
    }

    private fun drawTrackingBrackets(canvas: Canvas, rect: RectF, color: Int) {
        val pad = dpToPx(6f)
        val expanded = RectF(rect.left - pad, rect.top - pad, rect.right + pad, rect.bottom + pad)
        val minSide = minOf(expanded.width(), expanded.height()).coerceAtLeast(dpToPx(28f))
        val cornerLen = (minSide * 0.24f).coerceIn(dpToPx(12f), dpToPx(28f))
        val radius = (cornerLen * 0.35f).coerceAtMost(dpToPx(10f))

        trackingPaint.color = color
        val path = Path()
        // 左上
        path.moveTo(expanded.left, expanded.top + cornerLen)
        path.lineTo(expanded.left, expanded.top + radius)
        path.quadTo(expanded.left, expanded.top, expanded.left + radius, expanded.top)
        path.lineTo(expanded.left + cornerLen, expanded.top)
        // 右上
        path.moveTo(expanded.right - cornerLen, expanded.top)
        path.lineTo(expanded.right - radius, expanded.top)
        path.quadTo(expanded.right, expanded.top, expanded.right, expanded.top + radius)
        path.lineTo(expanded.right, expanded.top + cornerLen)
        // 右下
        path.moveTo(expanded.right, expanded.bottom - cornerLen)
        path.lineTo(expanded.right, expanded.bottom - radius)
        path.quadTo(expanded.right, expanded.bottom, expanded.right - radius, expanded.bottom)
        path.lineTo(expanded.right - cornerLen, expanded.bottom)
        // 左下
        path.moveTo(expanded.left + cornerLen, expanded.bottom)
        path.lineTo(expanded.left + radius, expanded.bottom)
        path.quadTo(expanded.left, expanded.bottom, expanded.left, expanded.bottom - radius)
        path.lineTo(expanded.left, expanded.bottom - cornerLen)

        canvas.drawPath(path, trackingPaint)
    }

    private fun drawActionCapsule(
        canvas: Canvas,
        anchorRect: RectF,
        data: BarcodeData,
        viewWidth: Float,
        viewHeight: Float,
    ): RectF {
        val parsed = BarcodeContentParser.parse(data.content)
        val rawLabel = parsed.displayLabel
        val label = if (rawLabel.length > MAX_CAPSULE_CHARS) {
            rawLabel.substring(0, MAX_CAPSULE_CHARS) + "…"
        } else {
            rawLabel
        }
        val textWidth = capsuleTextPaint.measureText(label)
        val padH = dpToPx(14f)
        val capsuleHeight = dpToPx(36f)
        val capsuleWidth = (textWidth + padH * 2f).coerceAtMost(viewWidth - dpToPx(32f))
        val margin = dpToPx(14f)
        val cx = anchorRect.centerX().coerceIn(capsuleWidth / 2f + margin, viewWidth - capsuleWidth / 2f - margin)
        val preferredTop = anchorRect.bottom + dpToPx(14f)
        val top = if (preferredTop + capsuleHeight < viewHeight - dpToPx(110f)) {
            preferredTop
        } else {
            (anchorRect.top - capsuleHeight - dpToPx(14f)).coerceAtLeast(dpToPx(84f))
        }
        val rect = RectF(cx - capsuleWidth / 2f, top, cx + capsuleWidth / 2f, top + capsuleHeight)
        val radius = capsuleHeight / 2f
        canvas.drawRoundRect(rect, radius, radius, capsuleBgPaint)
        val baseline = rect.centerY() - (capsuleTextPaint.descent() + capsuleTextPaint.ascent()) / 2f
        canvas.drawText(label, rect.centerX(), baseline, capsuleTextPaint)
        return rect
    }

    private fun drawFrozenMultiSelection(
        canvas: Canvas,
        viewWidth: Float,
        viewHeight: Float,
        pulsePhase: Float,
    ) {
        canvas.drawRect(0f, 0f, viewWidth, viewHeight, frozenMaskPaint)

        val baseRadius = dpToPx(MARKER_RADIUS_DP)
        val pulseRadius = baseRadius * (1.0f + 0.42f * pulsePhase)
        markerPulsePaint.alpha = ((1f - pulsePhase) * 140f).toInt().coerceIn(0, 140)

        for (barcode in frozenBarcodes) {
            drawTrackingBrackets(canvas, barcode.boundingBox, style.markerColor)
            canvas.drawCircle(barcode.markerX, barcode.markerY, pulseRadius, markerPulsePaint)
            canvas.drawCircle(barcode.markerX, barcode.markerY, baseRadius, markerFillPaint)
            canvas.drawCircle(barcode.markerX, barcode.markerY, baseRadius, markerStrokePaint)
            drawMarkerArrow(canvas, barcode.markerX, barcode.markerY, baseRadius * 0.42f)
        }

        val hint = context.getString(R.string.zxing_multi_code_hint, frozenBarcodes.size)
        val hintY = viewHeight - dpToPx(124f)
        canvas.drawText(hint, viewWidth / 2f, hintY, rescanTextPaint)

        val rescanLabel = context.getString(R.string.zxing_rescan)
        val btnW = (rescanTextPaint.measureText(rescanLabel) + dpToPx(44f)).coerceAtLeast(dpToPx(124f))
        val btnH = dpToPx(42f)
        val btnTop = viewHeight - dpToPx(96f)
        rescanButtonRect.set(
            (viewWidth - btnW) / 2f,
            btnTop,
            (viewWidth + btnW) / 2f,
            btnTop + btnH,
        )
        canvas.drawRoundRect(rescanButtonRect, btnH / 2f, btnH / 2f, rescanBgPaint)
        val textY = rescanButtonRect.centerY() - (rescanTextPaint.descent() + rescanTextPaint.ascent()) / 2f
        canvas.drawText(rescanLabel, rescanButtonRect.centerX(), textY, rescanTextPaint)
    }

    private fun drawMarkerArrow(canvas: Canvas, cx: Float, cy: Float, halfSize: Float) {
        val path = Path().apply {
            moveTo(cx - halfSize * 0.7f, cy)
            lineTo(cx + halfSize * 0.7f, cy)
            moveTo(cx + halfSize * 0.15f, cy - halfSize * 0.6f)
            lineTo(cx + halfSize * 0.75f, cy)
            lineTo(cx + halfSize * 0.15f, cy + halfSize * 0.6f)
        }
        canvas.drawPath(path, arrowPaint)
    }

    private fun drawConfirmedDotIfActive(canvas: Canvas) {
        val confirmed = confirmedBarcode ?: return
        val elapsed = SystemClock.elapsedRealtime() - confirmedAtMs
        if (elapsed >= CONFIRM_EFFECT_MS) {
            confirmedBarcode = null
            return
        }
        val progress = (elapsed.toFloat() / CONFIRM_EFFECT_MS.toFloat()).coerceIn(0f, 1f)
        val radius = dpToPx(16f) * (0.75f + 0.35f * progress)
        drawTrackingBrackets(canvas, confirmed.boundingBox, style.markerColor)
        canvas.drawCircle(confirmed.markerX, confirmed.markerY, radius, markerFillPaint)
        canvas.drawCircle(confirmed.markerX, confirmed.markerY, radius, markerStrokePaint)
    }

    private fun drawFocusIndicatorIfActive(canvas: Canvas) {
        if (focusTriggeredAtMs <= 0L) {
            return
        }
        val elapsed = SystemClock.elapsedRealtime() - focusTriggeredAtMs
        if (elapsed >= FOCUS_EFFECT_MS) {
            focusTriggeredAtMs = 0L
            return
        }
        val progress = (elapsed.toFloat() / FOCUS_EFFECT_MS.toFloat()).coerceIn(0f, 1f)
        val radius = dpToPx(34f) * (1.28f - 0.32f * progress)
        val alpha = ((1f - progress) * 235f).toInt().coerceIn(0, 235)
        focusPaint.alpha = alpha
        canvas.drawCircle(focusX, focusY, radius, focusPaint)
        canvas.drawCircle(focusX, focusY, dpToPx(3.5f), focusPaint)
    }

    private fun initPaints() {
        trackingPaint.style = Paint.Style.STROKE
        trackingPaint.strokeWidth = dpToPx(3.2f)
        trackingPaint.strokeCap = Paint.Cap.ROUND
        trackingPaint.strokeJoin = Paint.Join.ROUND
        trackingPaint.color = style.trackingBoxColor

        capsuleBgPaint.style = Paint.Style.FILL
        capsuleBgPaint.color = CAPSULE_BG_COLOR

        capsuleTextPaint.color = Color.WHITE
        capsuleTextPaint.textSize = spToPx(13f)
        capsuleTextPaint.textAlign = Paint.Align.CENTER

        markerPulsePaint.style = Paint.Style.FILL
        markerPulsePaint.color = style.markerColor

        markerFillPaint.style = Paint.Style.FILL
        markerFillPaint.color = style.markerColor

        markerStrokePaint.style = Paint.Style.STROKE
        markerStrokePaint.strokeWidth = dpToPx(2.5f)
        markerStrokePaint.color = Color.WHITE

        arrowPaint.style = Paint.Style.STROKE
        arrowPaint.strokeWidth = dpToPx(2.2f)
        arrowPaint.strokeCap = Paint.Cap.ROUND
        arrowPaint.strokeJoin = Paint.Join.ROUND
        arrowPaint.color = Color.WHITE

        frozenMaskPaint.style = Paint.Style.FILL
        frozenMaskPaint.color = FROZEN_MASK_COLOR

        focusPaint.style = Paint.Style.STROKE
        focusPaint.strokeWidth = dpToPx(1.8f)
        focusPaint.color = style.cornerColor

        rescanBgPaint.style = Paint.Style.FILL
        rescanBgPaint.color = RESCAN_BG_COLOR

        rescanTextPaint.color = Color.WHITE
        rescanTextPaint.textSize = spToPx(14f)
        rescanTextPaint.textAlign = Paint.Align.CENTER
    }

    private fun stableKey(barcode: TrackedBarcode): String {
        return "${barcode.data.format.name}:${barcode.data.content}"
    }

    private fun lerp(start: Float, end: Float): Float {
        return start + (end - start) * SMOOTHING_ALPHA
    }

    private fun dpToPx(dp: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.resources.displayMetrics)
    }

    private fun spToPx(sp: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.resources.displayMetrics)
    }

    private data class TapTarget(
        val bounds: RectF,
        val data: BarcodeData,
    )

    companion object {
        private const val SMOOTHING_ALPHA = 0.36f
        private const val MARKER_RADIUS_DP = 20f
        private const val MARKER_HIT_RADIUS_DP = 38f
        private const val MAX_CAPSULE_CHARS = 28
        private const val CONFIRM_EFFECT_MS = 380L
        private const val FOCUS_EFFECT_MS = 650L
        private const val CAPSULE_BG_COLOR = 0xD9111827.toInt()
        private const val FROZEN_MASK_COLOR = 0x8C000000.toInt()
        private const val RESCAN_BG_COLOR = 0xCC1E293B.toInt()
    }
}
