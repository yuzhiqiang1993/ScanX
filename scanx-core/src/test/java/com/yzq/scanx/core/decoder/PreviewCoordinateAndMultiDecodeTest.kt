package com.yzq.scanx.core.decoder

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.yzq.scanx.core.encode.BarcodeOptions
import com.yzq.scanx.core.encode.QrCodeGenerator
import com.yzq.scanx.core.encode.QrCodeOptions
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeDecodeRequest
import com.yzq.scanx.core.model.BarcodeFormat
import com.yzq.scanx.core.model.BarcodeFrameResult
import com.yzq.scanx.core.model.LuminanceFrame
import com.yzq.scanx.core.model.NormalizedRect
import kotlin.math.hypot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PreviewCoordinateAndMultiDecodeTest {

    @Test
    fun `mapNormalizedPoint matches FILL_CENTER crop math accurately on tall screen`() {
        // 720x1280 竖屏帧映射到 1080x2400 全面屏：scale = max(1.5, 1.875) = 1.875
        // scaledWidth = 1350, offsetX = (1080 - 1350) / 2 = -135
        val metrics = PreviewCoordinateMapper.ViewportMetrics(
            frameWidth = 720,
            frameHeight = 1280,
            viewWidth = 1080f,
            viewHeight = 2400f,
            scaleMode = PreviewCoordinateMapper.ScaleMode.FILL_CENTER,
        )
        val center = PreviewCoordinateMapper.mapNormalizedPoint(0.5f, 0.5f, metrics)
        assertEquals(540f, center.x, 0.5f)
        assertEquals(1200f, center.y, 0.5f)

        val origin = PreviewCoordinateMapper.mapNormalizedPoint(0f, 0f, metrics)
        assertEquals(-135f, origin.x, 0.5f)
        assertEquals(0f, origin.y, 0.5f)
    }

    @Test
    fun `resolveOverlappingMarkers separates tightly clustered barcodes`() {
        val codeA = BarcodeData(
            content = "A",
            format = BarcodeFormat.QR_CODE,
            boundingBox = NormalizedRect(0.45f, 0.45f, 0.55f, 0.55f),
        )
        val codeB = BarcodeData(
            content = "B",
            format = BarcodeFormat.QR_CODE,
            boundingBox = NormalizedRect(0.46f, 0.45f, 0.56f, 0.55f),
        )
        val frame = BarcodeFrameResult(listOf(codeA, codeB), frameWidth = 1000, frameHeight = 1000)
        val tracked = PreviewCoordinateMapper.mapFrameToTracked(
            frameResult = frame,
            viewport = PreviewCoordinateMapper.TrackingViewport(
                viewWidth = 1000f,
                viewHeight = 1000f,
                minMarkerDistancePx = 120f,
            ),
        )
        assertEquals(2, tracked.size)
        val distance = hypot(
            (tracked[1].markerX - tracked[0].markerX).toDouble(),
            (tracked[1].markerY - tracked[0].markerY).toDouble(),
        )
        assertTrue("标点防重叠后间距应不小于 115px，实际=$distance", distance >= 115.0)
    }

    @Test
    fun `ZxingJavaDecoder decodes multiple QR codes in a single bitmap with normalized boxes`() = runTest {
        val qr1 = QrCodeGenerator.generateQrCode("MULTI-CODE-1", QrCodeOptions(sizePx = 300, margin = 2)).getOrThrow()
        val qr2 = QrCodeGenerator.generateQrCode("MULTI-CODE-2", QrCodeOptions(sizePx = 300, margin = 2)).getOrThrow()
        val canvasBitmap = Bitmap.createBitmap(800, 420, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(qr1, 40f, 60f, null)
        canvas.drawBitmap(qr2, 460f, 60f, null)

        val decoder = ZxingJavaDecoder()
        val result = decoder.decodeBitmapAll(
            bitmap = canvasBitmap,
            request = BarcodeDecodeRequest(formats = BarcodeFormat.QR_ONLY, maxBarcodes = 4),
        )
        assertTrue(result.isSuccess)
        val barcodes = result.getOrThrow().barcodes
        assertEquals(2, barcodes.size)
        val contents = barcodes.map { item -> item.content }.toSet()
        assertEquals(setOf("MULTI-CODE-1", "MULTI-CODE-2"), contents)
        for (barcode in barcodes) {
            assertNotNull(barcode.boundingBox)
            assertTrue(barcode.boundingBox?.isValid() == true)
        }
    }

    @Test
    fun `ZxingJavaDecoder decodes vertical 90-degree CODE_128 barcode via orthogonal fallback`() {
        val horizontal = QrCodeGenerator.generateBarcode(
            content = "VERTICAL-1D-9988",
            options = BarcodeOptions(format = BarcodeFormat.CODE_128, widthPx = 500, heightPx = 180),
        ).getOrThrow()

        // 构造垂直摆放的一维码亮度帧（把横条码逆时针放成竖条码，帧标记 rotationDegrees = 0）
        val w = horizontal.width
        val h = horizontal.height
        val pixels = IntArray(w * h)
        horizontal.getPixels(pixels, 0, w, 0, 0, w, h)
        val horizontalLuma = ByteArray(w * h) { index ->
            val color = pixels[index]
            ((Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000).toByte()
        }
        val verticalFrame = FrameGeometry.rotateLuminance(
            LuminanceFrame(horizontalLuma, w, h, rotationDegrees = 0),
            rotationDegrees = 270,
        )

        val decoder = ZxingJavaDecoder()
        val result = decoder.decodeLuminanceAll(
            frame = verticalFrame,
            request = BarcodeDecodeRequest(
                formats = BarcodeFormat.ONE_D,
                enableOneDMultiOrientation = true,
            ),
        )
        assertTrue(result.isSuccess)
        assertEquals("VERTICAL-1D-9988", result.getOrThrow().barcodes.first().content)
        assertEquals(BarcodeFormat.CODE_128, result.getOrThrow().barcodes.first().format)
    }
}
