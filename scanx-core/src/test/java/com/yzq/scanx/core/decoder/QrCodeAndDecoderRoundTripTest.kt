package com.yzq.scanx.core.decoder

import android.graphics.Bitmap
import android.graphics.Color
import com.yzq.scanx.core.encode.BarcodeOptions
import com.yzq.scanx.core.encode.QrCodeGenerator
import com.yzq.scanx.core.encode.QrCodeOptions
import com.yzq.scanx.core.model.BarcodeDecodeRequest
import com.yzq.scanx.core.model.BarcodeFormat
import com.yzq.scanx.core.model.LuminanceFrame
import com.yzq.scanx.core.model.NormalizedRect
import com.yzq.scanx.core.model.ScanSource
import com.yzq.scanx.core.model.ScanXException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QrCodeAndDecoderRoundTripTest {

    @Test
    fun `generateQrCode and decodeBitmap round trip with utf8 content`() = runTest {
        val text = "https://github.com/yuzhiqiang1993/ScanX?ver=3.0&中文=测试"
        val bitmap = QrCodeGenerator.generateQrCode(text, QrCodeOptions(sizePx = 400)).getOrThrow()

        val decoder = ZxingJavaDecoder()
        val decoded = decoder.decodeBitmap(bitmap, BarcodeDecodeRequest(formats = BarcodeFormat.QR_ONLY))
        assertTrue(decoded.isSuccess)
        assertEquals(text, decoded.getOrThrow().content)
        assertEquals(BarcodeFormat.QR_CODE, decoded.getOrThrow().format)
        assertEquals(ScanSource.GALLERY, decoded.getOrThrow().source)
    }

    @Test
    fun `generateQrCode with centered logo still decodes cleanly`() = runTest {
        val logo = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.parseColor("#22C55E"))
        }
        val text = "scanx-3.0-logo-roundtrip"
        val bitmap = QrCodeGenerator.generateQrCode(
            content = text,
            options = QrCodeOptions(sizePx = 512, logo = logo, logoRatio = 0.2f),
        ).getOrThrow()

        val decoded = ImageBarcodeDecoder.decodeBitmap(bitmap)
        assertTrue(decoded.isSuccess)
        assertEquals(text, decoded.getOrThrow().content)
    }

    @Test
    fun `inverted dark-background white qr code decodes when tryInverted enabled`() = runTest {
        val text = "inverted-qr-code-3.0"
        val bitmap = QrCodeGenerator.generateQrCode(
            content = text,
            options = QrCodeOptions(
                sizePx = 400,
                foregroundColor = Color.WHITE,
                backgroundColor = Color.BLACK,
            ),
        ).getOrThrow()

        val decoder = ZxingJavaDecoder()
        val decoded = decoder.decodeBitmap(
            bitmap,
            BarcodeDecodeRequest(formats = BarcodeFormat.QR_ONLY, tryInverted = true),
        )
        assertTrue(decoded.isSuccess)
        assertEquals(text, decoded.getOrThrow().content)
    }

    @Test
    fun `generateBarcode CODE_128 and decodeBitmap round trip`() = runTest {
        val text = "SCANX-300-2026"
        val bitmap = QrCodeGenerator.generateBarcode(
            content = text,
            options = BarcodeOptions(format = BarcodeFormat.CODE_128, widthPx = 600, heightPx = 200),
        ).getOrThrow()

        val decoder = ZxingJavaDecoder()
        val decoded = decoder.decodeBitmap(bitmap, BarcodeDecodeRequest(formats = BarcodeFormat.ONE_D))
        assertTrue(decoded.isSuccess)
        assertEquals(text, decoded.getOrThrow().content)
        assertEquals(BarcodeFormat.CODE_128, decoded.getOrThrow().format)
    }

    @Test
    fun `decodeLuminance succeeds with 90 degree rotation and centered roi`() {
        val text = "luminance-roi-test"
        val bitmap = QrCodeGenerator.generateQrCode(text, QrCodeOptions(sizePx = 300, margin = 4)).getOrThrow()
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val luma = ByteArray(width * height) { idx ->
            val color = pixels[idx]
            val r = Color.red(color)
            val g = Color.green(color)
            val b = Color.blue(color)
            ((r * 299 + g * 587 + b * 114) / 1000).toByte()
        }

        val frame = LuminanceFrame(luma, width, height, rotationDegrees = 90)
        val decoder = ZxingJavaDecoder()
        val decoded = decoder.decodeLuminance(
            frame = frame,
            request = BarcodeDecodeRequest(
                formats = BarcodeFormat.QR_ONLY,
                roi = NormalizedRect(0.05f, 0.05f, 0.95f, 0.95f),
            ),
        )
        assertTrue(decoded.isSuccess)
        assertEquals(text, decoded.getOrThrow().content)
    }

    @Test
    fun `generateQrCode rejects invalid options without crashing`() {
        val emptyResult = QrCodeGenerator.generateQrCode("   ")
        assertTrue(emptyResult.exceptionOrNull() is ScanXException.InvalidArgument)

        val badSize = QrCodeGenerator.generateQrCode("abc", QrCodeOptions(sizePx = 0))
        assertTrue(badSize.exceptionOrNull() is ScanXException.InvalidArgument)

        val hugeSize = QrCodeGenerator.generateQrCode("abc", QrCodeOptions(sizePx = 8192))
        assertTrue(hugeSize.exceptionOrNull() is ScanXException.InvalidArgument)
    }
}
