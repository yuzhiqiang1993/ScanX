package com.yzq.scanx.sample

import android.graphics.Bitmap
import com.yzq.scanx.core.decoder.ZxingJavaDecoderFactory
import com.yzq.scanx.mlkit.MlKitDecoderFactory
import com.yzq.scanx.zxingcpp.ZxingCppDecoderFactory

/**
 * 示例首页唯一不可变 UI 状态快照（单向数据流）
 */
data class MainUiState(
    val engine: EngineOption = EngineOption.ZXING_CPP,
    val preset: PresetOption = PresetOption.MODERN,
    val fullScreenScan: Boolean = true,
    val autoZoomEnabled: Boolean = true,
    val multiCodeSelectionEnabled: Boolean = true,
    val result: ResultDisplay? = null,
    val generatedBitmap: Bitmap? = null,
) {

    /** 首页可选解码引擎枚举 */
    enum class EngineOption(
        val factoryClassName: String,
        val displayName: String,
        val engineTag: String,
    ) {
        ZXING_CPP(ZxingCppDecoderFactory::class.java.name, "ZXing-C++", "zxing-cpp"),
        ML_KIT(MlKitDecoderFactory::class.java.name, "ML Kit", "mlkit"),
        ZXING_JAVA(ZxingJavaDecoderFactory::class.java.name, "ZXing Java", "zxing-java"),
    }

    /** 首页可选取景与交互预设枚举 */
    enum class PresetOption(val displayName: String) {
        MODERN("现代光束"),
        IOS("iOS 贴附确认"),
        ONE_D("一维码宽框"),
        CLASSIC("经典边框"),
    }

    /** 最近一次扫码或验码展示数据 */
    data class ResultDisplay(
        val formatLabel: String,
        val semanticLabel: String,
        val sourceLabel: String,
        val engineTag: String,
        val content: String,
        val isError: Boolean = false,
    )
}
