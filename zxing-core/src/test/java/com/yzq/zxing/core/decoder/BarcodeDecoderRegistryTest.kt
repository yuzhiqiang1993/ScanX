package com.yzq.zxing.core.decoder

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeDecodeRequest
import com.yzq.zxing.core.model.ZxingException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeDecoderRegistryTest {

    @After
    fun tearDown() {
        BarcodeDecoderRegistry.setDefaultFactory(null)
    }

    @Test
    fun `availableFactories always includes zxing-java fallback`() {
        val factories = BarcodeDecoderRegistry.availableFactories()
        assertTrue(factories.any { factory -> factory.id == ZxingJavaDecoder.ENGINE_ID })
    }

    @Test
    fun `setDefaultFactory overrides default creation and unknown class falls back safely`() {
        val customFactory = FakeDecoderFactory()
        BarcodeDecoderRegistry.setDefaultFactory(customFactory)

        val created = BarcodeDecoderRegistry.createDefault()
        assertEquals("fake-engine", created.name)

        val fallback = BarcodeDecoderRegistry.createByClassName("com.yzq.zxing.NonExistentFactory")
        assertEquals("fake-engine", fallback.name)
    }

    @Test
    fun `calculateInSampleSize keeps image near target dimension`() {
        assertEquals(1, ImageBarcodeDecoder.calculateInSampleSize(800, 600, 1024))
        assertEquals(2, ImageBarcodeDecoder.calculateInSampleSize(2400, 1800, 1024))
        assertEquals(4, ImageBarcodeDecoder.calculateInSampleSize(4096, 3072, 1024))
    }

    private class FakeDecoderFactory : BarcodeDecoderFactory {
        override val id: String = "fake-engine"
        override val displayName: String = "Fake Engine"
        override val priority: Int = 999

        override fun create(): BarcodeDecoder = object : BarcodeDecoder {
            override val name: String = "fake-engine"

            override suspend fun decode(
                imageProxy: ImageProxy,
                request: BarcodeDecodeRequest,
            ): Result<BarcodeData> = Result.failure(ZxingException.NotFound())

            override suspend fun decodeBitmap(
                bitmap: Bitmap,
                request: BarcodeDecodeRequest,
            ): Result<BarcodeData> = Result.failure(ZxingException.NotFound())
        }
    }
}
