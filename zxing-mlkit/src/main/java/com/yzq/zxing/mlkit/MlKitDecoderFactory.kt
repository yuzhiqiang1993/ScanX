package com.yzq.zxing.mlkit

import com.yzq.zxing.core.decoder.BarcodeDecoder
import com.yzq.zxing.core.decoder.BarcodeDecoderFactory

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
