package com.yzq.scanx.sample

/**
 * 示例首页唯一不可变 UI 状态快照（单向数据流）
 */
data class MainUiState(
    val engine: SampleEngineOption = SampleEngineOption.ZXING_CPP,
    val result: ResultDisplay? = null,
) {

    /** 最近一次扫码或相册识图结果模型 */
    data class ResultDisplay(
        val formatLabel: String,
        val semanticLabel: String,
        val sourceLabel: String,
        val engineTag: String,
        val content: String,
        val isError: Boolean = false,
    )
}
