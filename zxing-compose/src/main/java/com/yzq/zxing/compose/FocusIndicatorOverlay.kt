package com.yzq.zxing.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * 点击对焦缩放淡出水波纹指示圈
 */
@Composable
fun FocusIndicatorOverlay(
    indicator: FocusIndicatorState?,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFF22C55E),
) {
    if (indicator == null) {
        return
    }
    val progress = remember(indicator.triggerId) { Animatable(0f) }
    LaunchedEffect(indicator.triggerId) {
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(durationMillis = 620))
    }

    val current = progress.value
    if (current >= 1f) {
        return
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        val radius = 34.dp.toPx() * (1.28f - 0.32f * current)
        val alpha = (1f - current).coerceIn(0f, 1f)
        val center = Offset(indicator.x, indicator.y)
        drawCircle(
            color = color.copy(alpha = alpha),
            radius = radius,
            center = center,
            style = Stroke(width = 1.8.dp.toPx()),
        )
        drawCircle(
            color = color.copy(alpha = alpha),
            radius = 3.5.dp.toPx(),
            center = center,
        )
    }
}
