package com.yzq.zxing.compose

import androidx.camera.compose.CameraXViewfinder
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yzq.zxing.core.decoder.BarcodeDecoder
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.ScanConfig
import com.yzq.zxing.core.model.ScanError

/**
 * 基于 `androidx.camera:camera-compose` (`CameraXViewfinder`) 的原生 Jetpack Compose 扫码组件
 *
 * 无 `AndroidView` 套壳，支持点击对焦、双指缩放、可插拔解码器与自定义覆盖层（overlay slot）。
 *
 * @param onBarcodeDetected 条码识别成功回调
 * @param modifier 外层修饰符
 * @param state 扫码状态控制器，默认自动创建并与当前组合生命周期绑定
 * @param config 扫码配置（变更时自动重绑分析器与引擎）
 * @param decoder 可选显式解码器；为 null 时按 [ScanConfig] / SPI 自动装配
 * @param onError 相机初始化失败回调
 * @param overlay 扫描框覆盖层，默认渲染 [ScanOverlay]，可传入自定义 Composable 完全替换
 */
@Composable
fun BarcodeScanner(
    onBarcodeDetected: (BarcodeData) -> Unit,
    modifier: Modifier = Modifier,
    state: BarcodeScannerState = rememberBarcodeScannerState(),
    config: ScanConfig = ScanConfig(),
    decoder: BarcodeDecoder? = null,
    onError: (ScanError) -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {
        ScanOverlay(
            style = config.overlayStyle,
            onFramingRectChanged = { roi -> state.updateRoi(roi) },
        )
    },
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val hostView = LocalView.current
    val coroutineScope = rememberCoroutineScope()
    val latestOnDetected by rememberUpdatedState(onBarcodeDetected)
    val latestOnError by rememberUpdatedState(onError)
    val surfaceRequest by state.surfaceRequest.collectAsState()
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

    Box(modifier = modifier) {
        val activeRequest = surfaceRequest
        if (activeRequest != null) {
            CameraXViewfinder(
                surfaceRequest = activeRequest,
                coordinateTransformer = coordinateTransformer,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(state, activeRequest) {
                        detectTransformGestures { centroid, pan, zoom, rotation ->
                            if (zoom != 1f) {
                                state.scaleZoomBy(zoom)
                            }
                        }
                    }
                    .pointerInput(state, activeRequest) {
                        detectTapGestures { tapOffset ->
                            val surfacePoint = with(coordinateTransformer) {
                                tapOffset.transform()
                            }
                            val resolution = activeRequest.resolution
                            state.focusAtSurfacePoint(
                                surfaceOffset = surfacePoint,
                                surfaceWidth = resolution.width.toFloat(),
                                surfaceHeight = resolution.height.toFloat(),
                            )
                        }
                    },
            )
        }
        overlay()
    }
}
