package com.yzq.scanx.sample

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.toColorInt
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.NormalizedRect
import com.yzq.scanx.core.model.ScanInteractionMode
import com.yzq.scanx.core.model.ScanOverlayStyle
import com.yzq.scanx.core.model.TrackedBarcode
import com.yzq.scanx.view.ScannerOverlay

/**
 * 示例：完全自定义覆盖层 View，通过实现 [ScannerOverlay] 演示无需拷贝库源码即可自绘极简准星与贴附框
 */
class MinimalCrosshairOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr), ScannerOverlay {

    private val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = "#38BDF8".toColorInt()
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 2.5f
        strokeCap = Paint.Cap.ROUND
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = "#F59E0B".toColorInt()
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 3f
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = "#33F59E0B".toColorInt()
        style = Paint.Style.FILL
    }
    private val drawRect = RectF()

    private var tracked: List<TrackedBarcode> = emptyList()
    private var frozen: List<TrackedBarcode> = emptyList()
    private var onSelect: ((BarcodeData) -> Unit)? = null
    private var onTap: ((BarcodeData) -> Unit)? = null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height * 0.45f
        val arm = resources.displayMetrics.density * 18f
        canvas.drawLine(cx - arm, cy, cx + arm, cy, crosshairPaint)
        canvas.drawLine(cx, cy - arm, cx, cy + arm, crosshairPaint)

        val list = if (frozen.isNotEmpty()) {
            frozen
        } else {
            tracked
        }
        val radius = resources.displayMetrics.density * 10f
        for (item in list) {
            drawRect.set(item.boundingBox)
            canvas.drawRoundRect(drawRect, radius, radius, fillPaint)
            canvas.drawRoundRect(drawRect, radius, radius, trackPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) {
            return frozen.isNotEmpty()
        }
        val list = if (frozen.isNotEmpty()) {
            frozen
        } else {
            tracked
        }
        val hit = list.firstOrNull { item -> item.boundingBox.contains(event.x, event.y) }
        if (hit != null) {
            performClick()
            onSelect?.invoke(hit.data) ?: onTap?.invoke(hit.data)
            return true
        }
        return false
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun setOverlayStyle(style: ScanOverlayStyle) {
        invalidate()
    }

    override fun getFramingRectNormalized(): NormalizedRect = NormalizedRect.FULL

    override fun onTrackedBarcodesUpdated(
        barcodes: List<TrackedBarcode>,
        interactionMode: ScanInteractionMode,
    ) {
        tracked = barcodes
        invalidate()
    }

    override fun onSingleCodeConfirmed(barcode: TrackedBarcode) {
        tracked = listOf(barcode)
        invalidate()
    }

    override fun onMultiBarcodesFrozen(
        barcodes: List<TrackedBarcode>,
        onSelect: (BarcodeData) -> Unit,
        onRescan: () -> Unit,
    ) {
        frozen = barcodes
        this.onSelect = onSelect
        invalidate()
    }

    override fun onClearFrozenSelection() {
        frozen = emptyList()
        onSelect = null
        invalidate()
    }

    override fun onFocusIndicatorTriggered(x: Float, y: Float) = Unit

    override fun setOnBarcodeTapListener(listener: ((BarcodeData) -> Unit)?) {
        onTap = listener
    }

    override fun pauseAnimation() = Unit

    override fun resumeAnimation() = Unit
}
