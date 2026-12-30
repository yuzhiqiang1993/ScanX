package com.yzq.scanx.compose

import androidx.camera.compose.CameraXViewfinder
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yzq.scanx.core.decoder.BarcodeDecoder
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanError

/**
 * 基于 `androidx.camera:camera-compose` (`CameraXViewfinder`) 的原生 Jetpack Compose 扫码组件
 *
 * 内置：
 * - 点击对焦（带波纹指示）、双指缩放、双击 1x/2x 快速变焦；
 * - 远距离小码自动变焦、连续扫码多策略去重、iOS 风格贴附追踪与多码同屏标点选择；
 * - 全开放 [ScannerOverlayScope] `overlay` 插槽，支持局部组合或 100% 重写自定义扫码界面。
 */
@Composable
fun BarcodeScanner(
    onBarcodeDetected: (BarcodeData) -> Unit,
    modifier: Modifier = Modifier,
    state: BarcodeScannerState = rememberBarcodeScannerState(),
    config: ScanConfig = ScanConfig(),
    decoder: BarcodeDecoder? = null,
    onError: (ScanError) -> Unit = {},
    overlay: @Composable ScannerOverlayScope.() -> Unit = {
        DefaultScannerOverlay()
    },
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val hostView = LocalView.current
    val coroutineScope = rememberCoroutineScope()
    val latestOnDetected by rememberUpdatedState(onBarcodeDetected)
    val latestOnError by rememberUpdatedState(onError)

    val surfaceRequest by state.surfaceRequest.collectAsState()
    val cameraState by state.cameraState.collectAsState()
    val trackedBarcodes by state.trackedBarcodes.collectAsState()
    val frozenBarcodes by state.frozenBarcodes.collectAsState()
    val focusIndicator by state.focusIndicator.collectAsState()
    val coordinateTransformer = remember { MutableCoordinateTransformer() }

    LaunchedEffect(lifecycleOwner, config, decoder) {
        val callbacks = BarcodeScannerState.SessionCallbacks(
            hapticViewProvider = { hostView },
            onBarcodeDetected = { barcodeData -> latestOnDetected(barcodeData) },
            onError = { scanError -> latestOnError(scanError) },
        )
        state.bindSession(
            lifecycleOwner = lifecycleOwner,
            scope = coroutineScope,
            config = config,
            decoder = decoder,
            callbacks = callbacks,
        )
    }

    DisposableEffect(lifecycleOwner, state) {
        onDispose {
            state.unbindSession()
        }
    }

    Box(
        modifier = modifier.onSizeChanged { intSize ->
            state.updateViewportSize(intSize.width.toFloat(), intSize.height.toFloat())
        },
    ) {
        val activeRequest = surfaceRequest
        val isFrozen = frozenBarcodes.isNotEmpty()
        if (activeRequest != null) {
            CameraXViewfinder(
                surfaceRequest = activeRequest,
                coordinateTransformer = coordinateTransformer,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(state, activeRequest, isFrozen) {
                        if (isFrozen) {
                            return@pointerInput
                        }
                        detectTransformGestures { centroid, pan, zoom, rotation ->
                            if (zoom != 1f) {
                                state.scaleZoomBy(zoom)
                            }
                        }
                    }
                    .pointerInput(state, activeRequest, config.doubleTapZoomEnabled, isFrozen) {
                        if (isFrozen) {
                            return@pointerInput
                        }
                        detectTapGestures(
                            onDoubleTap = { tapOffset ->
                                if (config.doubleTapZoomEnabled) {
                                    state.toggleDoubleTapZoom()
                                }
                            },
                            onTap = { tapOffset ->
                                val surfacePoint = with(coordinateTransformer) {
                                    tapOffset.transform()
                                }
                                val resolution = activeRequest.resolution
                                state.focusAtSurfacePoint(
                                    tapOffsetInView = tapOffset,
                                    surfaceOffset = surfacePoint,
                                    surfaceWidth = resolution.width.toFloat(),
                                    surfaceHeight = resolution.height.toFloat(),
                                )
                            },
                        )
                    },
            )
        }

        val overlayScope = ScannerOverlayScope(
            boxScope = this,
            scannerState = state,
            cameraState = cameraState,
            config = config,
            trackedBarcodes = trackedBarcodes,
            frozenBarcodes = frozenBarcodes,
            focusIndicator = focusIndicator,
            onSelectBarcode = { selected -> state.confirmBarcodeSelection(selected) },
            onRescan = { state.resumeScanning() },
            onFramingRectChanged = { roi -> state.updateRoi(roi) },
        )
        overlayScope.overlay()
    }
}

/**
 * 默认组合覆盖层：按当前状态自动编排取景框、实时贴附框、多码标点与点击对焦指示圈
 */
@Composable
fun ScannerOverlayScope.DefaultScannerOverlay() {
    if (frozenBarcodes.isNotEmpty()) {
        MultiBarcodeMarkerOverlay(
            barcodes = frozenBarcodes,
            onSelect = onSelectBarcode,
            onRescan = onRescan,
            style = config.overlayStyle,
        )
    } else {
        ScanOverlay(
            style = config.overlayStyle,
            onFramingRectChanged = onFramingRectChanged,
        )
        BarcodeTrackingOverlay(
            barcodes = trackedBarcodes,
            style = config.overlayStyle,
            interactionMode = config.interactionMode,
            onBarcodeClick = onSelectBarcode,
        )
        if (config.overlayStyle.showFocusIndicator) {
            FocusIndicatorOverlay(
                indicator = focusIndicator,
                color = Color(config.overlayStyle.cornerColor),
            )
        }
    }
}
