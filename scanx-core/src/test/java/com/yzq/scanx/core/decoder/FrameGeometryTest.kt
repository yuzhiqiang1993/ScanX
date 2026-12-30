package com.yzq.scanx.core.decoder

import com.yzq.scanx.core.model.LuminanceFrame
import com.yzq.scanx.core.model.NormalizedRect
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FrameGeometryTest {

    @Test
    fun `computeClampedCropRect clamps out-of-bounds and invalid roi safely`() {
        val full = FrameGeometry.computeClampedCropRect(1000, 800, null)
        assertEquals(0, full.left)
        assertEquals(0, full.top)
        assertEquals(1000, full.right)
        assertEquals(800, full.bottom)

        val inverted = FrameGeometry.computeClampedCropRect(
            1000,
            800,
            NormalizedRect(0.8f, 0.8f, 0.2f, 0.2f),
        )
        assertEquals(1000, inverted.width())
        assertEquals(800, inverted.height())

        val overflow = FrameGeometry.computeClampedCropRect(
            100,
            100,
            NormalizedRect(-0.5f, 0.99f, 1.5f, 1.5f),
        )
        assertEquals(0, overflow.left)
        assertEquals(99, overflow.top)
        assertEquals(100, overflow.right)
        assertEquals(100, overflow.bottom)
    }

    @Test
    fun `mapDisplayRoiToSensorRect maps 90 degree portrait roi accurately`() {
        // 传感器原始分辨率 1000x500（横屏），顺时针旋转 90° 后显示为 500x1000（竖屏）
        // 显示画面上半部分 [left=0.2, top=0.1, right=0.8, bottom=0.4]
        val sensorRect = FrameGeometry.mapDisplayRoiToSensorRect(
            sensorWidth = 1000,
            sensorHeight = 500,
            rotationDegrees = 90,
            displayRoi = NormalizedRect(0.2f, 0.1f, 0.8f, 0.4f),
        )
        assertEquals(100, sensorRect.left)
        assertEquals(100, sensorRect.top)
        assertEquals(400, sensorRect.right)
        assertEquals(400, sensorRect.bottom)
    }

    @Test
    fun `extractCompactYPlane handles rowStride padding and reuses buffer`() {
        val width = 3
        val height = 2
        val rowStride = 5
        val padded = byteArrayOf(
            1, 2, 3, 99, 99,
            4, 5, 6, 88, 88,
        )
        val reuse = ByteArray(10)
        val compact = FrameGeometry.extractCompactYPlane(
            buffer = ByteBuffer.wrap(padded),
            spec = FrameGeometry.YPlaneSpec(
                width = width,
                height = height,
                rowStride = rowStride,
                pixelStride = 1,
            ),
            reuseBuffer = reuse,
        )
        assertSame(reuse, compact)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), compact.copyOf(6))
    }

    @Test
    fun `rotateLuminance rotates 90 180 and 270 degrees accurately`() {
        // 3x2:
        // 1 2 3
        // 4 5 6
        val src = LuminanceFrame(byteArrayOf(1, 2, 3, 4, 5, 6), width = 3, height = 2)

        val rot90 = FrameGeometry.rotateLuminance(src, 90)
        assertEquals(2, rot90.width)
        assertEquals(3, rot90.height)
        // 顺时针 90°:
        // 4 1
        // 5 2
        // 6 3
        assertArrayEquals(byteArrayOf(4, 1, 5, 2, 6, 3), rot90.data)

        val rot180 = FrameGeometry.rotateLuminance(src, 180)
        assertEquals(3, rot180.width)
        assertEquals(2, rot180.height)
        assertArrayEquals(byteArrayOf(6, 5, 4, 3, 2, 1), rot180.data)

        val rot270 = FrameGeometry.rotateLuminance(src, 270)
        assertEquals(2, rot270.width)
        assertEquals(3, rot270.height)
        // 顺时针 270°:
        // 3 6
        // 2 5
        // 1 4
        assertArrayEquals(byteArrayOf(3, 6, 2, 5, 1, 4), rot270.data)
    }
}
