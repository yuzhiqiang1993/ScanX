package com.yzq.scanx.compose

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Stable
import com.yzq.scanx.core.camera.CameraSessionState
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.NormalizedRect
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.TrackedBarcode

/**
 * 传递给 [BarcodeScanner] `overlay` 插槽的组合作用域
 *
 * 业务方可在 `overlay` 中直接消费实时映射好的屏幕坐标 [trackedBarcodes]、多码冻结列表 [frozenBarcodes]、
 * 对焦指示点 [focusIndicator] 与相机控制状态 [cameraState]，按需混搭内置原子层或从零自定义 UI。
 */
@Stable
class ScannerOverlayScope internal constructor(
    private val boxScope: BoxScope,
    val scannerState: BarcodeScannerState,
    val cameraState: CameraSessionState,
    val config: ScanConfig,
    val trackedBarcodes: List<TrackedBarcode>,
    val frozenBarcodes: List<TrackedBarcode>,
    val focusIndicator: FocusIndicatorState?,
    val onSelectBarcode: (BarcodeData) -> Unit,
    val onRescan: () -> Unit,
    val onFramingRectChanged: (NormalizedRect) -> Unit,
) : BoxScope by boxScope
