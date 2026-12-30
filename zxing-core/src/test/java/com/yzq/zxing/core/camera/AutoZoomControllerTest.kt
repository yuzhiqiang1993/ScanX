package com.yzq.zxing.core.camera

import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeFormat
import com.yzq.zxing.core.model.NormalizedRect
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoZoomControllerTest {

    @Test
    fun `zooms in smoothly for distant tiny barcode and respects cooldown and cap`() {
        val controller = AutoZoomController(
            enabled = true,
            maxAutoZoomRatio = 3.5f,
            cooldownMs = 500L,
            manualOverrideWindowMs = 4000L,
        )
        val tinyCode = BarcodeData(
            content = "FAR-AWAY",
            format = BarcodeFormat.QR_CODE,
            boundingBox = NormalizedRect(0.45f, 0.45f, 0.55f, 0.55f), // extent = 0.10 < 0.18
        )

        val firstZoom = controller.evaluateDetectedBarcodes(
            barcodes = listOf(tinyCode),
            currentRatio = 1.0f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 8.0f,
            nowElapsedMs = 1000L,
        )
        assertNotNull(firstZoom)
        assertTrue(firstZoom!! > 1.2f && firstZoom <= 3.5f)

        // 冷却期内不应再次触发
        val duringCooldown = controller.evaluateDetectedBarcodes(
            barcodes = listOf(tinyCode),
            currentRatio = firstZoom,
            minZoomRatio = 1.0f,
            maxZoomRatio = 8.0f,
            nowElapsedMs = 1200L,
        )
        assertNull(duringCooldown)
    }

    @Test
    fun `yields control during manual zoom override window`() {
        val controller = AutoZoomController(
            enabled = true,
            cooldownMs = 100L,
            manualOverrideWindowMs = 3000L,
        )
        controller.onManualZoomInteraction(nowElapsedMs = 2000L)

        val blocked = controller.evaluateEngineSuggestion(
            suggestedRatio = 2.5f,
            currentRatio = 1.0f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 5.0f,
            nowElapsedMs = 4000L,
        )
        assertNull(blocked)

        val resumed = controller.evaluateEngineSuggestion(
            suggestedRatio = 2.5f,
            currentRatio = 1.0f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 5.0f,
            nowElapsedMs = 5500L,
        )
        assertNotNull(resumed)
        assertTrue(resumed!! > 1.0f)
    }

    @Test
    fun `does not zoom when barcode already fills sufficient area`() {
        val controller = AutoZoomController(enabled = true)
        val largeCode = BarcodeData(
            content = "CLOSE-UP",
            format = BarcodeFormat.QR_CODE,
            boundingBox = NormalizedRect(0.25f, 0.25f, 0.75f, 0.75f),
        )
        val zoom = controller.evaluateDetectedBarcodes(
            barcodes = listOf(largeCode),
            currentRatio = 1.0f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 6.0f,
            nowElapsedMs = 1000L,
        )
        assertNull(zoom)
    }
}
