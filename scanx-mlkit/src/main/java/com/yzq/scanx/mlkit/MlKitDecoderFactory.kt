package com.yzq.scanx.mlkit

import com.yzq.scanx.core.decoder.BarcodeDecoder
import com.yzq.scanx.core.decoder.BarcodeDecoderFactory

/**
 * Google ML Kit 离线解码引擎 SPI 工厂
 */
class MlKitDecoderFactory : BarcodeDecoderFactory {

    override val id: String = MlKitBarcodeDecoder.ENGINE_ID

    override val displayName: String = "Google ML Kit (Offline)"

    override val priority: Int = PRIORITY

    override fun create(): BarcodeDecoder = MlKitBarcodeDecoder()

    companion object {
        const val PRIORITY: Int = 180
    }
}
