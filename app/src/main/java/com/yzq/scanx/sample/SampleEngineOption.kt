package com.yzq.scanx.sample

import com.yzq.scanx.core.decoder.ZxingJavaDecoderFactory
import com.yzq.scanx.mlkit.MlKitDecoderFactory
import com.yzq.scanx.zxingcpp.ZxingCppDecoderFactory

/**
 * 示例应用可选解码引擎配置
 */
enum class SampleEngineOption(
    val factoryClassName: String,
    val displayName: String,
    val engineTag: String,
) {
    ZXING_CPP(ZxingCppDecoderFactory::class.java.name, "ZXing-C++", "zxing-cpp"),
    ML_KIT(MlKitDecoderFactory::class.java.name, "ML Kit", "mlkit"),
    ZXING_JAVA(ZxingJavaDecoderFactory::class.java.name, "ZXing Java", "zxing-java");

    companion object {
        fun fromFactoryClassName(className: String?): SampleEngineOption {
            return entries.firstOrNull { option -> option.factoryClassName == className } ?: ZXING_CPP
        }
    }
}
