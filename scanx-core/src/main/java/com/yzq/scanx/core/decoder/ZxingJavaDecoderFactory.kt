package com.yzq.scanx.core.decoder

/**
 * 内置纯 Java ZXing 引擎工厂（作为零 native 依赖的兜底默认实现）
 */
class ZxingJavaDecoderFactory : BarcodeDecoderFactory {

    override val id: String = ZxingJavaDecoder.ENGINE_ID

    override val displayName: String = "ZXing Java"

    override val priority: Int = PRIORITY

    override fun create(): BarcodeDecoder = ZxingJavaDecoder()

    companion object {
        const val PRIORITY: Int = 100
    }
}
