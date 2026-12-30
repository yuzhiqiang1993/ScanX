package com.yzq.scanx.core.camera

import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeFrameResult
import com.yzq.scanx.core.model.NormalizedRect

/**
 * [BarcodeFrameAnalyzer] 的外部交互与追踪回调集合
 *
 * @property roiProvider 非全屏模式下的归一化裁剪区域提供器
 * @property onBarcodeDetected 单码或连续扫码通过确认后的业务回调
 * @property onFrameTracked 每帧追踪快照回调（含“是否已扫描”查询函数），用于驱动实时贴附框
 * @property onMultiBarcodesDetected 单次模式下同帧命中多个条码时的回调（触发冻结标点选择）
 * @property onLowLightChanged 暗光状态变化回调
 * @property onAutoZoomRequested 自动变焦控制器建议的目标变焦倍率回调
 * @property currentZoomProvider 当前相机（当前倍率, 最小倍率, 最大倍率）快照提供器
 */
data class BarcodeAnalyzerCallbacks(
    val roiProvider: () -> NormalizedRect? = { null },
    val onBarcodeDetected: (BarcodeData) -> Unit,
    val onFrameTracked: (BarcodeFrameResult, (BarcodeData) -> Boolean) -> Unit = { frame, check -> },
    val onMultiBarcodesDetected: (BarcodeFrameResult) -> Unit = { frame -> },
    val onLowLightChanged: (Boolean) -> Unit = { lowLight -> },
    val onAutoZoomRequested: (Float) -> Unit = { ratio -> },
    val currentZoomProvider: () -> Triple<Float, Float, Float> = { Triple(1f, 1f, 1f) },
)
