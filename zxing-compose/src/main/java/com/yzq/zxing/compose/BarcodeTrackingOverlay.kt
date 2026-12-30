package com.yzq.zxing.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.zxing.core.decoder.BarcodeContentParser
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.ScanInteractionMode
import com.yzq.zxing.core.model.ScanOverlayStyle
import com.yzq.zxing.core.model.TrackedBarcode
import kotlin.math.roundToInt

/**
 * iOS 风格实时条码贴附追踪层
 *
 * 在每个识别到的条码四周绘制圆弧四角贴附框（支持已扫描去重态柔和变色）；
 * 当处于 [ScanInteractionMode.TAP_TO_CONFIRM] 模式时，在主目标下方弹出悬浮内容胶囊供用户点击确认。
 */
@Composable
fun BarcodeTrackingOverlay(
    barcodes: List<TrackedBarcode>,
    modifier: Modifier = Modifier,
    style: ScanOverlayStyle = ScanOverlayStyle(),
    interactionMode: ScanInteractionMode = ScanInteractionMode.AUTO_RETURN,
    onBarcodeClick: (BarcodeData) -> Unit = {},
) {
    if (!style.showTrackingBox || barcodes.isEmpty()) {
        return
    }
    val density = LocalDensity.current
    val trackingColor = Color(style.trackingBoxColor)
    val scannedColor = Color(style.scannedBoxColor)

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padPx = 6.dp.toPx()
            val strokePx = 3.2.dp.toPx()
            for (barcode in barcodes) {
                val rect = Rect(
                    left = barcode.boundingBox.left - padPx,
                    top = barcode.boundingBox.top - padPx,
                    right = barcode.boundingBox.right + padPx,
                    bottom = barcode.boundingBox.bottom + padPx,
                )
                val minSide = minOf(rect.width, rect.height).coerceAtLeast(28.dp.toPx())
                val cornerLen = (minSide * 0.24f).coerceIn(12.dp.toPx(), 28.dp.toPx())
                val radius = (cornerLen * 0.35f).coerceAtMost(10.dp.toPx())
                val path = buildTrackingBracketPath(rect, cornerLen, radius)
                val color = if (barcode.isAlreadyScanned) {
                    scannedColor
                } else {
                    trackingColor
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }

        if (interactionMode == ScanInteractionMode.TAP_TO_CONFIRM) {
            val primary = barcodes.first()
            val parsed = BarcodeContentParser.parse(primary.data.content)
            val capsuleOffsetY = with(density) { (primary.boundingBox.bottom + 14.dp.toPx()).roundToInt() }
            val capsuleOffsetX = with(density) {
                (primary.boundingBox.centerX() - 100.dp.toPx()).roundToInt().coerceAtLeast(16.dp.roundToPx())
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(capsuleOffsetX, capsuleOffsetY) }
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xD9111827))
                    .clickable { onBarcodeClick(primary.data) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                BasicText(
                    text = parsed.displayLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = Color.White, fontSize = 13.sp),
                )
            }
        }
    }
}

private fun buildTrackingBracketPath(rect: Rect, cornerLen: Float, radius: Float): Path {
    return Path().apply {
        moveTo(rect.left, rect.top + cornerLen)
        lineTo(rect.left, rect.top + radius)
        quadraticTo(rect.left, rect.top, rect.left + radius, rect.top)
        lineTo(rect.left + cornerLen, rect.top)

        moveTo(rect.right - cornerLen, rect.top)
        lineTo(rect.right - radius, rect.top)
        quadraticTo(rect.right, rect.top, rect.right, rect.top + radius)
        lineTo(rect.right, rect.top + cornerLen)

        moveTo(rect.right, rect.bottom - cornerLen)
        lineTo(rect.right, rect.bottom - radius)
        quadraticTo(rect.right, rect.bottom, rect.right - radius, rect.bottom)
        lineTo(rect.right - cornerLen, rect.bottom)

        moveTo(rect.left + cornerLen, rect.bottom)
        lineTo(rect.left + radius, rect.bottom)
        quadraticTo(rect.left, rect.bottom, rect.left, rect.bottom - radius)
        lineTo(rect.left, rect.bottom - cornerLen)
    }
}
