package com.yzq.zxing.core.decoder

/**
 * 解码引擎工厂接口，支持通过 Java SPI (`META-INF/services`) 自动发现并按优先级装配
 */
interface BarcodeDecoderFactory {

    /** 工厂唯一标识，例如 "zxing-cpp"、"mlkit"、"zxing-java" */
    val id: String

    /** 展示名称，供设置页或调试界面呈现 */
    val displayName: String

    /**
     * 自动选择优先级，数值越大优先级越高
     *
     * 约定：ZXing-C++ = 200，ML Kit = 180，ZXing-Java = 100
     */
    val priority: Int

    /** 创建新的解码器实例 */
    fun create(): BarcodeDecoder
}
