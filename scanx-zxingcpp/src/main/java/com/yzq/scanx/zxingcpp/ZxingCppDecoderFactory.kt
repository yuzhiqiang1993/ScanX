package com.yzq.scanx.zxingcpp

import com.yzq.scanx.core.decoder.BarcodeDecoder
import com.yzq.scanx.core.decoder.BarcodeDecoderFactory

/**
 * ZXing-C++ 原生解码引擎 SPI 工厂
 *
 * 引入 `zxing-zxingcpp` 模块后自动以最高优先级（200）接管默认解码能力。
 */
class ZxingCppDecoderFactory : BarcodeDecoderFactory {

    override val id: String = ZxingCppDecoder.ENGINE_ID

    override val displayName: String = "ZXing-C++ (Native)"

    override val priority: Int = PRIORITY

    override fun create(): BarcodeDecoder = ZxingCppDecoder()

    companion object {
        const val PRIORITY: Int = 200
    }
}
