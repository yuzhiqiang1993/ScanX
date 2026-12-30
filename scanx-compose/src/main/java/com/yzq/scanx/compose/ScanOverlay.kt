package com.yzq.scanx.compose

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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import com.yzq.scanx.core.model.NormalizedRect
import com.yzq.scanx.core.model.ScanOverlayPreset
import com.yzq.scanx.core.model.ScanOverlayStyle

/**
 * 纯 Compose Canvas 绘制的现代扫描取景框，支持 5 套视觉预设与一维码宽矩形比例
 *
 * @param modifier 修饰符
 * @param style 颜色、预设、宽高比与圆角配置
 * @param onFramingRectChanged 取景框归一化坐标变化回调，供外层同步给 ROI 裁剪器
 */
@Composable
fun ScanOverlay(
    modifier: Modifier = Modifier,
    style: ScanOverlayStyle = ScanOverlayStyle(),
    onFramingRectChanged: (NormalizedRect) -> Unit = {},
) {
    if (style.preset == ScanOverlayPreset.IOS_TRACKING || style.preset == ScanOverlayPreset.MINIMAL) {
        onFramingRectChanged(NormalizedRect.FULL)
        return
    }

    val transition = rememberInfiniteTransition(label = "scanx_scan_line")
    val lineProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SCAN_LINE_DURATION_MS, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scanx_scan_line_progress",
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
        val cornerRadiusPx = style.frameCornerRadiusDp.dp.toPx()
            .coerceAtMost(minOf(frameRect.width, frameRect.height) * 0.25f)

        drawRoundedMask(frameRect, cornerRadiusPx, Color(style.maskColor))
        style.frameBorderColor?.let { borderColor ->
            drawRoundRect(
                color = Color(borderColor),
                topLeft = frameRect.topLeft,
                size = frameRect.size,
                cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        drawRoundedCorners(frameRect, cornerRadiusPx, Color(style.cornerColor))
        when (style.preset) {
            ScanOverlayPreset.MODERN_BEAM -> {
                drawModernBeam(frameRect, cornerRadiusPx, Color(style.scanLineColor), lineProgress)
            }

            ScanOverlayPreset.GRID_BEAM -> {
                drawGridBeam(frameRect, cornerRadiusPx, Color(style.scanLineColor), lineProgress)
            }

            else -> {
                drawClassicScanLine(frameRect, Color(style.scanLineColor), lineProgress)
            }
        }
    }
}

private fun computeFrameRect(canvasSize: Size, style: ScanOverlayStyle): Rect {
    val ratio = style.frameWidthRatio.coerceIn(
        ScanOverlayStyle.MIN_FRAME_RATIO,
        ScanOverlayStyle.MAX_FRAME_RATIO,
    )
    val aspect = style.frameAspectRatio.coerceIn(
        ScanOverlayStyle.MIN_ASPECT_RATIO,
        ScanOverlayStyle.MAX_ASPECT_RATIO,
    )
    val frameWidth = minOf(canvasSize.width, canvasSize.height) * ratio
    val frameHeight = (frameWidth / aspect).coerceIn(canvasSize.height * 0.14f, canvasSize.height * 0.65f)
    val bias = style.frameVerticalBias.coerceIn(
        ScanOverlayStyle.MIN_VERTICAL_BIAS,
        ScanOverlayStyle.MAX_VERTICAL_BIAS,
    )
    val left = (canvasSize.width - frameWidth) / 2f
    val top = (canvasSize.height * bias - frameHeight / 2f)
        .coerceIn(0f, (canvasSize.height - frameHeight).coerceAtLeast(0f))
    return Rect(left, top, left + frameWidth, top + frameHeight)
}

private fun DrawScope.drawRoundedMask(frameRect: Rect, radiusPx: Float, maskColor: Color) {
    val maskPath = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(Offset.Zero, size))
        addRoundRect(RoundRect(frameRect, CornerRadius(radiusPx, radiusPx)))
    }
    drawPath(maskPath, color = maskColor)
}

private fun DrawScope.drawRoundedCorners(frameRect: Rect, radiusPx: Float, cornerColor: Color) {
    val strokeWidth = 3.5.dp.toPx()
    val cornerLength = (minOf(frameRect.width, frameRect.height) * CORNER_LENGTH_RATIO)
        .coerceIn(18.dp.toPx(), 32.dp.toPx())
    val l = frameRect.left
    val t = frameRect.top
    val r = frameRect.right
    val b = frameRect.bottom

    val path = Path().apply {
        moveTo(l, t + cornerLength)
        lineTo(l, t + radiusPx)
        quadraticTo(l, t, l + radiusPx, t)
        lineTo(l + cornerLength, t)

        moveTo(r - cornerLength, t)
        lineTo(r - radiusPx, t)
        quadraticTo(r, t, r, t + radiusPx)
        lineTo(r, t + cornerLength)

        moveTo(r, b - cornerLength)
        lineTo(r, b - radiusPx)
        quadraticTo(r, b, r - radiusPx, b)
        lineTo(r - cornerLength, b)

        moveTo(l + cornerLength, b)
        lineTo(l + radiusPx, b)
        quadraticTo(l, b, l, b - radiusPx)
        lineTo(l, b - cornerLength)
    }
    drawPath(
        path = path,
        color = cornerColor,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawModernBeam(
    frameRect: Rect,
    radiusPx: Float,
    lineColor: Color,
    progress: Float,
) {
    val lineHeight = 2.6.dp.toPx()
    val inset = 10.dp.toPx()
    val lineWidth = (frameRect.width - inset * 2f).coerceAtLeast(0f)
    val tailHeight = (frameRect.height * 0.16f).coerceIn(24.dp.toPx(), 52.dp.toPx())
    val travel = (frameRect.height - lineHeight - 12.dp.toPx()).coerceAtLeast(0f)
    val y = frameRect.top + 6.dp.toPx() + travel * progress
    val tailTop = (y - tailHeight).coerceAtLeast(frameRect.top)

    val frameClip = Path().apply {
        addRoundRect(RoundRect(frameRect, CornerRadius(radiusPx, radiusPx)))
    }
    clipPath(frameClip) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, lineColor.copy(alpha = 0.35f)),
                startY = tailTop,
                endY = y,
            ),
            topLeft = Offset(frameRect.left + inset, tailTop),
            size = Size(lineWidth, (y - tailTop).coerceAtLeast(0f)),
        )
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, lineColor, Color.Transparent),
                startX = frameRect.left + inset,
                endX = frameRect.right - inset,
            ),
            topLeft = Offset(frameRect.left + inset, y),
            size = Size(lineWidth, lineHeight),
            cornerRadius = CornerRadius(lineHeight / 2f, lineHeight / 2f),
        )
    }
}

private fun DrawScope.drawGridBeam(
    frameRect: Rect,
    radiusPx: Float,
    lineColor: Color,
    progress: Float,
) {
    val lineHeight = 2.6.dp.toPx()
    val inset = 4.dp.toPx()
    val bandWidth = (frameRect.width - inset * 2f).coerceAtLeast(0f)
    val bandHeight = (frameRect.height * 0.30f).coerceIn(56.dp.toPx(), 112.dp.toPx())
    val travel = (frameRect.height - lineHeight - 12.dp.toPx()).coerceAtLeast(0f)
    val y = frameRect.top + 6.dp.toPx() + travel * progress
    val bandTop = (y - bandHeight).coerceAtLeast(frameRect.top)
    val left = frameRect.left + inset
    val right = frameRect.right - inset

    val frameClip = Path().apply {
        addRoundRect(RoundRect(frameRect, CornerRadius(radiusPx, radiusPx)))
    }
    val gridPath = buildGridPath(left, bandTop, right, y, 14.dp.toPx().coerceAtLeast(1f))
    val fillBrush = Brush.verticalGradient(listOf(Color.Transparent, lineColor.copy(alpha = 0.19f)), bandTop, y)
    val gridBrush = Brush.verticalGradient(listOf(Color.Transparent, lineColor.copy(alpha = 0.58f)), bandTop, y)
    val barBrush = Brush.horizontalGradient(listOf(Color.Transparent, lineColor, Color.Transparent), left, right)
    clipPath(frameClip) {
        drawRect(brush = fillBrush, topLeft = Offset(left, bandTop), size = Size(bandWidth, (y - bandTop).coerceAtLeast(0f)))
        drawPath(path = gridPath, brush = gridBrush, style = Stroke(width = 1.dp.toPx()))
        drawRoundRect(
            brush = barBrush,
            topLeft = Offset(left, y),
            size = Size(bandWidth, lineHeight),
            cornerRadius = CornerRadius(lineHeight / 2f, lineHeight / 2f),
        )
    }
}

private fun buildGridPath(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    cellStep: Float,
): Path {
    return Path().apply {
        var x = left + cellStep
        while (x < right) {
            moveTo(x, top)
            lineTo(x, bottom)
            x += cellStep
        }
        var rowY = bottom - cellStep
        while (rowY > top) {
            moveTo(left, rowY)
            lineTo(right, rowY)
            rowY -= cellStep
        }
    }
}

private fun DrawScope.drawClassicScanLine(frameRect: Rect, lineColor: Color, progress: Float) {
    val lineHeight = 2.5.dp.toPx()
    val inset = 10.dp.toPx()
    val lineWidth = (frameRect.width - inset * 2f).coerceAtLeast(0f)
    val y = frameRect.top + (frameRect.height - lineHeight).coerceAtLeast(0f) * progress
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, lineColor, Color.Transparent),
            startX = frameRect.left + inset,
            endX = frameRect.right - inset,
        ),
        topLeft = Offset(frameRect.left + inset, y),
        size = Size(lineWidth, lineHeight),
        cornerRadius = CornerRadius(lineHeight / 2f, lineHeight / 2f),
    )
}

private const val CORNER_LENGTH_RATIO = 0.14f
private const val SCAN_LINE_DURATION_MS = 2100
