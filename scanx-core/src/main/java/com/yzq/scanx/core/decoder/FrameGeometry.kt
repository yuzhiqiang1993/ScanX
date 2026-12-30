package com.yzq.scanx.core.decoder

import android.graphics.Rect
import androidx.camera.core.ImageProxy
import com.yzq.scanx.core.model.LuminanceFrame
import com.yzq.scanx.core.model.NormalizedRect
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * 图像帧几何映射与 Y 平面处理工具（纯计算、无状态，支持缓冲复用与全边界钳位）
 */
object FrameGeometry {

    private const val SAMPLE_STEP = 16
    private const val UNSIGNED_BYTE_MASK = 0xFF
    private const val FULL_CIRCLE_DEGREES = 360

    /**
     * 将任意角度规范化为 0 / 90 / 180 / 270
     */
    fun normalizeRotation(rotationDegrees: Int): Int {
        val normalized = ((rotationDegrees % FULL_CIRCLE_DEGREES) + FULL_CIRCLE_DEGREES) % FULL_CIRCLE_DEGREES
        return when (normalized) {
            90, 180, 270 -> normalized
            else -> 0
        }
    }

    /**
     * 将显示坐标系（已旋转）中的归一化矩形 [roi] 映射到目标像素尺寸，并严格钳位防止越界
     */
    fun computeClampedCropRect(
        imageWidth: Int,
        imageHeight: Int,
        roi: NormalizedRect?,
    ): Rect {
        if (imageWidth <= 0 || imageHeight <= 0) {
            return Rect(0, 0, 0, 0)
        }
        if (roi == null || !roi.isValid()) {
            return Rect(0, 0, imageWidth, imageHeight)
        }
        val left = (roi.left.coerceIn(0f, 1f) * imageWidth).roundToInt().coerceIn(0, imageWidth - 1)
        val top = (roi.top.coerceIn(0f, 1f) * imageHeight).roundToInt().coerceIn(0, imageHeight - 1)
        val right = (roi.right.coerceIn(0f, 1f) * imageWidth).roundToInt().coerceIn(left + 1, imageWidth)
        val bottom = (roi.bottom.coerceIn(0f, 1f) * imageHeight).roundToInt().coerceIn(top + 1, imageHeight)
        return Rect(left, top, right, bottom)
    }

    /**
     * 将显示坐标系（已按 [rotationDegrees] 顺时针旋转后）的归一化 ROI 逆映射回原始传感器像素坐标系
     */
    fun mapDisplayRoiToSensorRect(
        sensorWidth: Int,
        sensorHeight: Int,
        rotationDegrees: Int,
        displayRoi: NormalizedRect?,
    ): Rect {
        if (sensorWidth <= 0 || sensorHeight <= 0) {
            return Rect(0, 0, 0, 0)
        }
        if (displayRoi == null || !displayRoi.isValid()) {
            return Rect(0, 0, sensorWidth, sensorHeight)
        }
        val l = displayRoi.left.coerceIn(0f, 1f)
        val t = displayRoi.top.coerceIn(0f, 1f)
        val r = displayRoi.right.coerceIn(0f, 1f)
        val b = displayRoi.bottom.coerceIn(0f, 1f)

        val sensorNormalized = when (normalizeRotation(rotationDegrees)) {
            90 -> NormalizedRect(left = t, top = 1f - r, right = b, bottom = 1f - l)
            180 -> NormalizedRect(left = 1f - r, top = 1f - b, right = 1f - l, bottom = 1f - t)
            270 -> NormalizedRect(left = 1f - b, top = l, right = 1f - t, bottom = r)
            else -> NormalizedRect(left = l, top = t, right = r, bottom = b)
        }
        return computeClampedCropRect(sensorWidth, sensorHeight, sensorNormalized)
    }

    /**
     * Y 平面尺寸与步长描述
     */
    data class YPlaneSpec(
        val width: Int,
        val height: Int,
        val rowStride: Int,
        val pixelStride: Int,
    )

    /**
     * 从 CameraX [ImageProxy] 的 Plane 0 提取紧凑 Y 亮度平面数据，支持外部缓冲区复用
     */
    fun extractLuminancePlane(
        imageProxy: ImageProxy,
        reuseBuffer: ByteArray? = null,
    ): LuminanceFrame {
        val width = imageProxy.width
        val height = imageProxy.height
        val plane = imageProxy.planes[0]
        val spec = YPlaneSpec(
            width = width,
            height = height,
            rowStride = plane.rowStride,
            pixelStride = plane.pixelStride,
        )
        val compact = extractCompactYPlane(
            buffer = plane.buffer,
            spec = spec,
            reuseBuffer = reuseBuffer,
        )
        return LuminanceFrame(
            data = compact,
            width = width,
            height = height,
            rotationDegrees = normalizeRotation(imageProxy.imageInfo.rotationDegrees),
        )
    }

    /**
     * 将带步长对齐（rowStride / pixelStride）的 Y 平面缓冲区压缩为紧凑的 width * height 字节数组
     */
    fun extractCompactYPlane(
        buffer: ByteBuffer,
        spec: YPlaneSpec,
        reuseBuffer: ByteArray? = null,
    ): ByteArray {
        val width = spec.width
        val height = spec.height
        val rowStride = spec.rowStride
        val pixelStride = spec.pixelStride
        val requiredSize = width * height
        val output = acquireBuffer(requiredSize, reuseBuffer)
        val duplicate = buffer.duplicate()
        duplicate.rewind()

        if (pixelStride == 1 && rowStride == width) {
            duplicate.get(output, 0, requiredSize)
            return output
        }
        if (pixelStride == 1) {
            for (row in 0 until height) {
                duplicate.position(row * rowStride)
                duplicate.get(output, row * width, width)
            }
            return output
        }
        for (row in 0 until height) {
            val rowOffset = row * rowStride
            val dstRowOffset = row * width
            for (col in 0 until width) {
                output[dstRowOffset + col] = duplicate.get(rowOffset + col * pixelStride)
            }
        }
        return output
    }

    /**
     * 对紧凑灰度帧执行顺时针 0 / 90 / 180 / 270 度旋转
     */
    fun rotateLuminance(
        frame: LuminanceFrame,
        rotationDegrees: Int,
        reuseBuffer: ByteArray? = null,
    ): LuminanceFrame {
        val normalized = normalizeRotation(rotationDegrees)
        if (normalized == 0) {
            return LuminanceFrame(frame.data, frame.width, frame.height, 0)
        }
        val output = acquireBuffer(frame.width * frame.height, reuseBuffer)
        return when (normalized) {
            90 -> rotate90(frame, output)
            180 -> rotate180(frame, output)
            270 -> rotate270(frame, output)
            else -> LuminanceFrame(frame.data, frame.width, frame.height, 0)
        }
    }

    private fun acquireBuffer(requiredSize: Int, reuseBuffer: ByteArray?): ByteArray {
        return if (reuseBuffer != null && reuseBuffer.size >= requiredSize) {
            reuseBuffer
        } else {
            ByteArray(requiredSize)
        }
    }

    private fun rotate90(frame: LuminanceFrame, output: ByteArray): LuminanceFrame {
        val width = frame.width
        val height = frame.height
        val src = frame.data
        for (y in 0 until height) {
            val srcRow = y * width
            val dstCol = height - 1 - y
            for (x in 0 until width) {
                output[x * height + dstCol] = src[srcRow + x]
            }
        }
        return LuminanceFrame(output, height, width, 0)
    }

    private fun rotate180(frame: LuminanceFrame, output: ByteArray): LuminanceFrame {
        val width = frame.width
        val height = frame.height
        val src = frame.data
        for (y in 0 until height) {
            val srcRow = y * width
            val dstRow = (height - 1 - y) * width
            for (x in 0 until width) {
                output[dstRow + (width - 1 - x)] = src[srcRow + x]
            }
        }
        return LuminanceFrame(output, width, height, 0)
    }

    private fun rotate270(frame: LuminanceFrame, output: ByteArray): LuminanceFrame {
        val width = frame.width
        val height = frame.height
        val src = frame.data
        for (y in 0 until height) {
            val srcRow = y * width
            for (x in 0 until width) {
                output[(width - 1 - x) * height + y] = src[srcRow + x]
            }
        }
        return LuminanceFrame(output, height, width, 0)
    }

    /**
     * 通过网格抽样快速估算 Y 平面平均亮度，返回范围 [0, 255]
     */
    fun estimateAverageLuma(imageProxy: ImageProxy): Int {
        val plane = imageProxy.planes[0]
        val buffer = plane.buffer.duplicate()
        val width = imageProxy.width
        val height = imageProxy.height
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val limit = buffer.limit()

        var sum = 0L
        var count = 0L
        var y = 0
        while (y < height) {
            val rowOffset = y * rowStride
            var x = 0
            while (x < width) {
                val index = rowOffset + x * pixelStride
                if (index < limit) {
                    sum += buffer.get(index).toInt() and UNSIGNED_BYTE_MASK
                    count++
                }
                x += SAMPLE_STEP
            }
            y += SAMPLE_STEP
        }
        return if (count > 0L) {
            (sum / count).toInt()
        } else {
            0
        }
    }
}
