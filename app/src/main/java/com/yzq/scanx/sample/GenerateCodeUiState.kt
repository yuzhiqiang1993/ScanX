package com.yzq.scanx.sample

import android.graphics.Bitmap

/**
 * 生码与多码验码页唯一不可变状态
 */
data class GenerateCodeUiState(
    val engine: SampleEngineOption = SampleEngineOption.ZXING_CPP,
    val generatedBitmap: Bitmap? = null,
    val verifyResult: MainUiState.ResultDisplay? = null,
)
