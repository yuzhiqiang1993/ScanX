package com.yzq.scanx.compose

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.ScanOverlayStyle
import com.yzq.scanx.core.model.TrackedBarcode
import kotlin.math.roundToInt

/**
 * 多码同屏选择标点覆盖层
 *
 * 画面冻结时在每个条码中心呈现带呼吸光晕的圆点箭头按钮，点击即回调选中，底部提供一键重扫。
 */
@Composable
fun MultiBarcodeMarkerOverlay(
    barcodes: List<TrackedBarcode>,
    onSelect: (BarcodeData) -> Unit,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier,
    style: ScanOverlayStyle = ScanOverlayStyle(),
    rescanLabel: String = "重新扫描",
) {
    if (barcodes.isEmpty()) {
        return
    }
    val density = LocalDensity.current
    val markerColor = Color(style.markerColor)
    val transition = rememberInfiniteTransition(label = "scanx_marker_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "scanx_marker_pulse_value",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0x8C000000)),
    ) {
        MultiBarcodePulseLayer(barcodes = barcodes, markerColor = markerColor, pulse = pulse)
        val markerSizePx = with(density) { 44.dp.toPx() }
        for (barcode in barcodes) {
            MultiBarcodeMarkerDot(
                barcode = barcode,
                markerColor = markerColor,
                markerSizePx = markerSizePx,
                onClick = { onSelect(barcode.data) },
            )
        }
        MultiBarcodeRescanPill(
            label = rescanLabel,
            onRescan = onRescan,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 52.dp),
        )
    }
}

@Composable
private fun MultiBarcodePulseLayer(
    barcodes: List<TrackedBarcode>,
    markerColor: Color,
    pulse: Float,
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val baseRadius = 20.dp.toPx()
        val pulseRadius = baseRadius * (1f + 0.48f * pulse)
        for (barcode in barcodes) {
            drawCircle(
                color = markerColor.copy(alpha = (1f - pulse) * 0.55f),
                radius = pulseRadius,
                center = Offset(barcode.markerX, barcode.markerY),
            )
        }
    }
}

@Composable
private fun MultiBarcodeMarkerDot(
    barcode: TrackedBarcode,
    markerColor: Color,
    markerSizePx: Float,
    onClick: () -> Unit,
) {
    val offsetX = (barcode.markerX - markerSizePx / 2f).roundToInt()
    val offsetY = (barcode.markerY - markerSizePx / 2f).roundToInt()
    Box(
        modifier = Modifier
            .offset { IntOffset(offsetX, offsetY) }
            .size(44.dp)
            .clip(CircleShape)
            .background(markerColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = Color.White,
                radius = size.minDimension / 2f - 1.5.dp.toPx(),
                style = Stroke(width = 2.5.dp.toPx()),
            )
            val cx = size.width / 2f
            val cy = size.height / 2f
            val half = 7.dp.toPx()
            val arrow = Path().apply {
                moveTo(cx - half * 0.7f, cy)
                lineTo(cx + half * 0.7f, cy)
                moveTo(cx + half * 0.15f, cy - half * 0.6f)
                lineTo(cx + half * 0.75f, cy)
                lineTo(cx + half * 0.15f, cy + half * 0.6f)
            }
            drawPath(
                path = arrow,
                color = Color.White,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
private fun MultiBarcodeRescanPill(
    label: String,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xCC1E293B))
            .clickable(onClick = onRescan)
            .padding(horizontal = 24.dp, vertical = 10.dp),
    ) {
        BasicText(
            text = label,
            style = TextStyle(color = Color.White, fontSize = 14.sp),
        )
    }
}
