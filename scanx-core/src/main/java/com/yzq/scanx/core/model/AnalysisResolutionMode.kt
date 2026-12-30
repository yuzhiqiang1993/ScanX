package com.yzq.scanx.core.model

/**
 * 相机分析流分辨率档位
 */
enum class AnalysisResolutionMode(
    val preferredWidth: Int,
    val preferredHeight: Int,
) {
    /** 均衡模式（720p），兼顾解码速度、发热与常规码识别率 */
    BALANCED(1280, 720),

    /** 高清模式（1080p），适用于密集长一维码、小尺寸 DataMatrix 与远距离小码 */
    HIGH_ACCURACY(1920, 1080),
}
