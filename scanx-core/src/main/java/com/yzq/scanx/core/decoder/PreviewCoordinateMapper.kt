package com.yzq.scanx.core.decoder

import android.graphics.RectF
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeFrameResult
import com.yzq.scanx.core.model.BarcodePoint
import com.yzq.scanx.core.model.NormalizedRect
import com.yzq.scanx.core.model.TrackedBarcode
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 相机 upright 归一化坐标系 `[0f, 1f]` 到 View / Compose 预览屏幕像素坐标系的精确映射工具
 *
 * 完整还原 `PreviewView(FILL_CENTER / FIT_CENTER)` 与 `CameraXViewfinder(ContentScale.Crop / Fit)`
 * 的等比缩放与居中裁剪几何关系，保证不同屏幕比例、旋转及折叠屏下贴附框与多码标点像素级对齐。
 */
object PreviewCoordinateMapper {

    /** 预览缩放模式，与 PreviewView / Compose ContentScale 语义一致 */
    enum class ScaleMode {
        /** 等比放大填满并居中裁剪（对应 PreviewView.FILL_CENTER / ContentScale.Crop） */
        FILL_CENTER,

        /** 等比完整适应并居中留边（对应 PreviewView.FIT_CENTER / ContentScale.Fit） */
        FIT_CENTER,
    }

    /** 映射上下文尺寸参数 */
    data class ViewportMetrics(
        val frameWidth: Int,
        val frameHeight: Int,
        val viewWidth: Float,
        val viewHeight: Float,
        val scaleMode: ScaleMode = ScaleMode.FILL_CENTER,
        val mirrorHorizontal: Boolean = false,
    )

    /**
     * 将 upright 图像中的归一化点 `[0f, 1f]` 映射到预览视图的像素坐标
     */
    fun mapNormalizedPoint(
        normalizedX: Float,
        normalizedY: Float,
        metrics: ViewportMetrics,
    ): BarcodePoint {
        if (metrics.frameWidth <= 0 || metrics.frameHeight <= 0 ||
            metrics.viewWidth <= 0f || metrics.viewHeight <= 0f
        ) {
            return BarcodePoint(0f, 0f)
        }
        val frameW = metrics.frameWidth.toFloat()
        val frameH = metrics.frameHeight.toFloat()
        val scaleX = metrics.viewWidth / frameW
        val scaleY = metrics.viewHeight / frameH
        val scale = when (metrics.scaleMode) {
            ScaleMode.FILL_CENTER -> maxOf(scaleX, scaleY)
            ScaleMode.FIT_CENTER -> minOf(scaleX, scaleY)
        }
        val scaledWidth = frameW * scale
        val scaledHeight = frameH * scale
        val offsetX = (metrics.viewWidth - scaledWidth) / 2f
        val offsetY = (metrics.viewHeight - scaledHeight) / 2f
        val effectiveX = if (metrics.mirrorHorizontal) {
            1f - normalizedX
        } else {
            normalizedX
        }
        return BarcodePoint(
            x = effectiveX * scaledWidth + offsetX,
            y = normalizedY * scaledHeight + offsetY,
        )
    }

    /** 多码映射所需的视图视口与标点防重叠参数 */
    data class TrackingViewport(
        val viewWidth: Float,
        val viewHeight: Float,
        val scaleMode: ScaleMode = ScaleMode.FILL_CENTER,
        val minMarkerDistancePx: Float = DEFAULT_MIN_MARKER_DISTANCE_PX,
        val mirrorHorizontal: Boolean = false,
    )

    /**
     * 将单帧多码结果全部映射为屏幕像素坐标下的 [TrackedBarcode] 列表，并自动解决邻近标点重叠
     */
    fun mapFrameToTracked(
        frameResult: BarcodeFrameResult,
        viewport: TrackingViewport,
        isAlreadyScannedProvider: (BarcodeData) -> Boolean = { data -> false },
    ): List<TrackedBarcode> {
        if (frameResult.barcodes.isEmpty() || viewport.viewWidth <= 0f || viewport.viewHeight <= 0f) {
            return emptyList()
        }
        val metrics = ViewportMetrics(
            frameWidth = frameResult.frameWidth,
            frameHeight = frameResult.frameHeight,
            viewWidth = viewport.viewWidth,
            viewHeight = viewport.viewHeight,
            scaleMode = viewport.scaleMode,
            mirrorHorizontal = viewport.mirrorHorizontal,
        )
        val mapped = frameResult.barcodes.mapIndexed { index, barcode ->
            mapSingleBarcode(
                data = barcode,
                index = index,
                metrics = metrics,
                isAlreadyScanned = isAlreadyScannedProvider(barcode),
            )
        }
        return resolveOverlappingMarkers(
            items = mapped,
            minDistancePx = viewport.minMarkerDistancePx,
            viewWidth = viewport.viewWidth,
            viewHeight = viewport.viewHeight,
        )
    }

    /**
     * 根据 upright 图像像素角点计算归一化角点列表与归一化边界框
     */
    fun buildNormalizedGeometry(
        pixelPoints: List<BarcodePoint>,
        uprightWidth: Int,
        uprightHeight: Int,
    ): Pair<NormalizedRect?, List<BarcodePoint>> {
        if (pixelPoints.isEmpty() || uprightWidth <= 0 || uprightHeight <= 0) {
            return Pair(null, emptyList())
        }
        val w = uprightWidth.toFloat()
        val h = uprightHeight.toFloat()
        val normalizedPoints = pixelPoints.map { point ->
            BarcodePoint(
                x = (point.x / w).coerceIn(0f, 1f),
                y = (point.y / h).coerceIn(0f, 1f),
            )
        }
        var minX = 1f
        var minY = 1f
        var maxX = 0f
        var maxY = 0f
        for (point in normalizedPoints) {
            if (point.x < minX) {
                minX = point.x
            }
            if (point.y < minY) {
                minY = point.y
            }
            if (point.x > maxX) {
                maxX = point.x
            }
            if (point.y > maxY) {
                maxY = point.y
            }
        }
        // 退化为近似共线点（如部分一维码只返回 2 个端点）时补齐最小厚度便于框选显示
        if (maxX - minX < MIN_BOX_SPAN) {
            val midX = (minX + maxX) / 2f
            minX = (midX - MIN_BOX_SPAN / 2f).coerceIn(0f, 1f)
            maxX = (midX + MIN_BOX_SPAN / 2f).coerceIn(0f, 1f)
        }
        if (maxY - minY < MIN_BOX_SPAN) {
            val midY = (minY + maxY) / 2f
            minY = (midY - MIN_BOX_SPAN / 2f).coerceIn(0f, 1f)
            maxY = (midY + MIN_BOX_SPAN / 2f).coerceIn(0f, 1f)
        }
        return Pair(NormalizedRect(minX, minY, maxX, maxY), normalizedPoints)
    }

    /**
     * 对彼此距离小于 [minDistancePx] 的多码标点做轻度斥力微调，防止紧挨着的码按钮叠在一起难以点击
     */
    fun resolveOverlappingMarkers(
        items: List<TrackedBarcode>,
        minDistancePx: Float,
        viewWidth: Float,
        viewHeight: Float,
    ): List<TrackedBarcode> {
        if (items.size <= 1 || minDistancePx <= 0f) {
            return items
        }
        val xs = FloatArray(items.size) { index -> items[index].markerX }
        val ys = FloatArray(items.size) { index -> items[index].markerY }
        val margin = (minDistancePx * 0.5f).coerceAtMost(minOf(viewWidth, viewHeight) * 0.25f)

        repeat(OVERLAP_RESOLVE_ITERATIONS) { iteration ->
            for (i in items.indices) {
                for (j in i + 1 until items.size) {
                    val dx = xs[j] - xs[i]
                    val dy = ys[j] - ys[i]
                    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                    if (dist < minDistancePx) {
                        val angle = if (dist < 0.5f) {
                            (i + j + 1) * 0.7f
                        } else {
                            atan2(dy.toDouble(), dx.toDouble()).toFloat()
                        }
                        val push = (minDistancePx - dist) / 2f + 1f
                        val shiftX = cos(angle.toDouble()).toFloat() * push
                        val shiftY = sin(angle.toDouble()).toFloat() * push
                        xs[i] = (xs[i] - shiftX).coerceIn(margin, (viewWidth - margin).coerceAtLeast(margin))
                        ys[i] = (ys[i] - shiftY).coerceIn(margin, (viewHeight - margin).coerceAtLeast(margin))
                        xs[j] = (xs[j] + shiftX).coerceIn(margin, (viewWidth - margin).coerceAtLeast(margin))
                        ys[j] = (ys[j] + shiftY).coerceIn(margin, (viewHeight - margin).coerceAtLeast(margin))
                    }
                }
            }
        }

        return items.mapIndexed { index, item ->
            item.copy(markerX = xs[index], markerY = ys[index])
        }
    }

    private fun mapSingleBarcode(
        data: BarcodeData,
        index: Int,
        metrics: ViewportMetrics,
        isAlreadyScanned: Boolean,
    ): TrackedBarcode {
        val quad = if (data.normalizedCornerPoints.isNotEmpty()) {
            data.normalizedCornerPoints.map { point ->
                mapNormalizedPoint(point.x, point.y, metrics)
            }
        } else {
            emptyList()
        }

        val box = resolveScreenRect(data.boundingBox, quad, metrics)
        val clampedMarkerX = box.centerX().coerceIn(0f, metrics.viewWidth)
        val clampedMarkerY = box.centerY().coerceIn(0f, metrics.viewHeight)
        return TrackedBarcode(
            trackingId = "${data.format.name}:${data.content}:$index",
            data = data,
            boundingBox = box,
            quadPoints = quad,
            markerX = clampedMarkerX,
            markerY = clampedMarkerY,
            isAlreadyScanned = isAlreadyScanned,
        )
    }

    private fun resolveScreenRect(
        normalizedBox: NormalizedRect?,
        mappedQuad: List<BarcodePoint>,
        metrics: ViewportMetrics,
    ): RectF {
        if (normalizedBox != null && normalizedBox.isValid()) {
            val topLeft = mapNormalizedPoint(normalizedBox.left, normalizedBox.top, metrics)
            val bottomRight = mapNormalizedPoint(normalizedBox.right, normalizedBox.bottom, metrics)
            return RectF(
                minOf(topLeft.x, bottomRight.x),
                minOf(topLeft.y, bottomRight.y),
                maxOf(topLeft.x, bottomRight.x),
                maxOf(topLeft.y, bottomRight.y),
            )
        }
        if (mappedQuad.isNotEmpty()) {
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = Float.MIN_VALUE
            var maxY = Float.MIN_VALUE
            for (point in mappedQuad) {
                if (point.x < minX) {
                    minX = point.x
                }
                if (point.y < minY) {
                    minY = point.y
                }
                if (point.x > maxX) {
                    maxX = point.x
                }
                if (point.y > maxY) {
                    maxY = point.y
                }
            }
            return RectF(minX, minY, maxX, maxY)
        }
        val cx = metrics.viewWidth / 2f
        val cy = metrics.viewHeight / 2f
        val half = minOf(metrics.viewWidth, metrics.viewHeight) * 0.12f
        return RectF(cx - half, cy - half, cx + half, cy + half)
    }

    private const val MIN_BOX_SPAN = 0.04f
    private const val DEFAULT_MIN_MARKER_DISTANCE_PX = 120f
    private const val OVERLAP_RESOLVE_ITERATIONS = 4
}
