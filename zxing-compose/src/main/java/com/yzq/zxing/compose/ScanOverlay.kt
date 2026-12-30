package com.yzq.zxing.compose

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.yzq.zxing.core.model.NormalizedRect
import com.yzq.zxing.core.model.ScanOverlayStyle

/**
 * 纯 Compose Canvas 绘制的现代扫描取景框
 *
 * @param modifier 修饰符
 * @param style 颜色、取景框比例与位置配置
 * @param onFramingRectChanged 取景框归一化坐标变化回调，供外层同步给 ROI 裁剪器
 */
@Composable
fun ScanOverlay(
    modifier: Modifier = Modifier,
    style: ScanOverlayStyle = ScanOverlayStyle(),
    onFramingRectChanged: (NormalizedRect) -> Unit = {},
) {
    val transition = rememberInfiniteTransition(label = "zxing_scan_line")
    val lineProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SCAN_LINE_DURATION_MS, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "zxing_scan_line_progress",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        if (size.width <= 0f || size.height <= 0f) {
            return@Canvas
        }
        val frameRect = computeFrameRect(size, style)
        onFramingRectChanged(
            NormalizedRect(
                left = (frameRect.left / size.width).coerceIn(0f, 1f),
                top = (frameRect.top / size.height).coerceIn(0f, 1f),
                right = (frameRect.right / size.width).coerceIn(0f, 1f),
                bottom = (frameRect.bottom / size.height).coerceIn(0f, 1f),
            )
        )
        drawMask(frameRect, Color(style.maskColor))
        style.frameBorderColor?.let { borderColor ->
            drawRect(
                color = Color(borderColor),
                topLeft = frameRect.topLeft,
                size = frameRect.size,
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        drawCorners(frameRect, Color(style.cornerColor))
        drawScanLine(frameRect, Color(style.scanLineColor), lineProgress)
    }
}

private fun computeFrameRect(canvasSize: Size, style: ScanOverlayStyle): Rect {
    val ratio = style.frameWidthRatio.coerceIn(
        ScanOverlayStyle.MIN_FRAME_RATIO,
        ScanOverlayStyle.MAX_FRAME_RATIO,
    )
    val side = minOf(canvasSize.width, canvasSize.height) * ratio
    val bias = style.frameVerticalBias.coerceIn(
        ScanOverlayStyle.MIN_VERTICAL_BIAS,
        ScanOverlayStyle.MAX_VERTICAL_BIAS,
    )
    val left = (canvasSize.width - side) / 2f
    val top = (canvasSize.height * bias - side / 2f)
        .coerceIn(0f, (canvasSize.height - side).coerceAtLeast(0f))
    return Rect(left, top, left + side, top + side)
}

private fun DrawScope.drawMask(frameRect: Rect, maskColor: Color) {
    drawRect(maskColor, Offset.Zero, Size(size.width, frameRect.top))
    drawRect(maskColor, Offset(0f, frameRect.top), Size(frameRect.left, frameRect.height))
    drawRect(
        maskColor,
        Offset(frameRect.right, frameRect.top),
        Size((size.width - frameRect.right).coerceAtLeast(0f), frameRect.height),
    )
    drawRect(
        maskColor,
        Offset(0f, frameRect.bottom),
        Size(size.width, (size.height - frameRect.bottom).coerceAtLeast(0f)),
    )
}

private fun DrawScope.drawCorners(frameRect: Rect, cornerColor: Color) {
    val strokeWidth = 3.5.dp.toPx()
    val cornerLength = (frameRect.width * CORNER_LENGTH_RATIO).coerceAtLeast(18.dp.toPx())
    val l = frameRect.left
    val t = frameRect.top
    val r = frameRect.right
    val b = frameRect.bottom

    drawLine(cornerColor, Offset(l, t), Offset(l + cornerLength, t), strokeWidth, StrokeCap.Round)
    drawLine(cornerColor, Offset(l, t), Offset(l, t + cornerLength), strokeWidth, StrokeCap.Round)
    drawLine(cornerColor, Offset(r - cornerLength, t), Offset(r, t), strokeWidth, StrokeCap.Round)
    drawLine(cornerColor, Offset(r, t), Offset(r, t + cornerLength), strokeWidth, StrokeCap.Round)
    drawLine(cornerColor, Offset(l, b - cornerLength), Offset(l, b), strokeWidth, StrokeCap.Round)
    drawLine(cornerColor, Offset(l, b), Offset(l + cornerLength, b), strokeWidth, StrokeCap.Round)
    drawLine(cornerColor, Offset(r - cornerLength, b), Offset(r, b), strokeWidth, StrokeCap.Round)
    drawLine(cornerColor, Offset(r, b - cornerLength), Offset(r, b), strokeWidth, StrokeCap.Round)
}

private fun DrawScope.drawScanLine(frameRect: Rect, lineColor: Color, progress: Float) {
    val lineHeight = 2.5.dp.toPx()
    val inset = 10.dp.toPx()
    val lineWidth = (frameRect.width - inset * 2f).coerceAtLeast(0f)
    val y = frameRect.top + (frameRect.height - lineHeight).coerceAtLeast(0f) * progress
    val brush = Brush.horizontalGradient(
        colors = listOf(Color.Transparent, lineColor, Color.Transparent),
        startX = frameRect.left + inset,
        endX = frameRect.right - inset,
    )
    drawRoundRect(
        brush = brush,
        topLeft = Offset(frameRect.left + inset, y),
        size = Size(lineWidth, lineHeight),
        cornerRadius = CornerRadius(lineHeight / 2f, lineHeight / 2f),
    )
}

private const val CORNER_LENGTH_RATIO = 0.09f
private const val SCAN_LINE_DURATION_MS = 2200
