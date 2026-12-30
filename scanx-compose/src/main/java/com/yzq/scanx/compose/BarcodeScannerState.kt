package com.yzq.scanx.compose

import android.content.Context
import android.util.Log
import android.view.View
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.LifecycleOwner
import com.yzq.scanx.core.camera.AutoZoomController
import com.yzq.scanx.core.camera.BarcodeAnalyzerCallbacks
import com.yzq.scanx.core.camera.BarcodeFrameAnalyzer
import com.yzq.scanx.core.camera.CameraSessionController
import com.yzq.scanx.core.camera.CameraSessionState
import com.yzq.scanx.core.decoder.BarcodeDecoder
import com.yzq.scanx.core.decoder.BarcodeDecoderRegistry
import com.yzq.scanx.core.decoder.PreviewCoordinateMapper
import com.yzq.scanx.core.feedback.ScanFeedbackManager
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeFrameResult
import com.yzq.scanx.core.model.CameraLensFacing
import com.yzq.scanx.core.model.NormalizedRect
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanError
import com.yzq.scanx.core.model.TrackedBarcode
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Jetpack Compose 原生扫码组件的状态持有者与控制器
 *
 * 整合相机流、可插拔解码器、自动变焦、连续扫码多策略去重、iOS 贴附实时追踪与多码同屏选择状态，
 * 全部通过响应式 [StateFlow] 暴露给 UI 层与自定义 Slot。
 */
@Stable
class BarcodeScannerState internal constructor(
    context: Context,
) {

    private val density: Float = context.resources.displayMetrics.density
    private val cameraController = CameraSessionController(context)
    private val feedbackManager = ScanFeedbackManager(context)
    private val focusCounter = AtomicLong(0L)

    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)

    /** 供 `CameraXViewfinder` 渲染的实时预览流请求 */
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    /** 相机与扫描实时状态（闪光灯、暗光、变焦倍率、生效引擎） */
    val cameraState: StateFlow<CameraSessionState> = cameraController.state

    private val _trackedBarcodes = MutableStateFlow<List<TrackedBarcode>>(emptyList())

    /** 当前帧映射到预览屏幕像素坐标系的实时追踪条码列表 */
    val trackedBarcodes: StateFlow<List<TrackedBarcode>> = _trackedBarcodes.asStateFlow()

    private val _frozenBarcodes = MutableStateFlow<List<TrackedBarcode>>(emptyList())

    /** 多码同屏选择模式下被定格的候选条码列表（非空即处于多码选择态） */
    val frozenBarcodes: StateFlow<List<TrackedBarcode>> = _frozenBarcodes.asStateFlow()

    private val _focusIndicator = MutableStateFlow<FocusIndicatorState?>(null)

    /** 最近一次点击对焦的屏幕坐标点 */
    val focusIndicator: StateFlow<FocusIndicatorState?> = _focusIndicator.asStateFlow()

    @Volatile
    private var currentRoi: NormalizedRect = NormalizedRect.FULL

    @Volatile
    private var viewportWidthPx: Float = 0f

    @Volatile
    private var viewportHeightPx: Float = 0f

    private var activeConfig: ScanConfig = ScanConfig()
    private var activeCallbacks: SessionCallbacks? = null
    private var activeAnalyzer: BarcodeFrameAnalyzer? = null
    private var activeDecoder: BarcodeDecoder? = null
    private var ownsDecoder: Boolean = false
    private var confirmJob: Job? = null

    /** 切换手电筒状态 */
    fun toggleTorch(): Boolean = cameraController.toggleTorch()

    /** 显式设置手电筒状态 */
    fun setTorchEnabled(enabled: Boolean): Boolean = cameraController.setTorchEnabled(enabled)

    /** 缩放变焦（通常由双指缩放手势驱动） */
    fun scaleZoomBy(scaleFactor: Float) {
        cameraController.scaleZoomBy(scaleFactor)
        activeAnalyzer?.notifyManualZoom()
    }

    /** 双击预览画面在 1x / 2x 间快速切换 */
    fun toggleDoubleTapZoom(): Float {
        val ratio = cameraController.toggleDoubleTapZoom()
        activeAnalyzer?.notifyManualZoom()
        return ratio
    }

    /** 设置绝对变焦倍率 */
    fun setZoomRatio(zoomRatio: Float) {
        cameraController.setZoomRatio(zoomRatio)
        activeAnalyzer?.notifyManualZoom()
    }

    /** 暂停条码帧解析 */
    fun pauseScanning() {
        activeAnalyzer?.pause()
    }

    /** 恢复条码帧解析并退出多码选择冻结态 */
    fun resumeScanning() {
        _frozenBarcodes.value = emptyList()
        activeAnalyzer?.resume()
    }

    /** 清空连续扫码去重历史（适合盘点重来） */
    fun resetDeduplication() {
        activeAnalyzer?.resetDeduplication()
    }

    /** 确认选中指定条码（用于 iOS 贴附点击确认或多码标点点击） */
    fun confirmBarcodeSelection(data: BarcodeData) {
        val callbacks = activeCallbacks ?: return
        feedbackManager.notifySuccess(activeConfig.playBeep, activeConfig.vibrate, callbacks.hapticViewProvider())
        _frozenBarcodes.value = emptyList()
        if (!activeConfig.continuousScan) {
            activeAnalyzer?.pause()
        }
        callbacks.onBarcodeDetected(data)
    }

    /** 触发指定表面坐标的单点对焦与测光，并同步驱动 UI 对焦波纹点 */
    fun focusAtSurfacePoint(
        tapOffsetInView: Offset,
        surfaceOffset: Offset,
        surfaceWidth: Float,
        surfaceHeight: Float,
    ) {
        if (surfaceWidth <= 0f || surfaceHeight <= 0f) {
            return
        }
        val factory = SurfaceOrientedMeteringPointFactory(surfaceWidth, surfaceHeight)
        val point = factory.createPoint(surfaceOffset.x, surfaceOffset.y)
        cameraController.focusAt(point)
        _focusIndicator.value = FocusIndicatorState(
            x = tapOffsetInView.x,
            y = tapOffsetInView.y,
            triggerId = focusCounter.incrementAndGet(),
        )
    }

    internal fun updateViewportSize(widthPx: Float, heightPx: Float) {
        viewportWidthPx = widthPx
        viewportHeightPx = heightPx
    }

    internal fun updateRoi(roi: NormalizedRect) {
        currentRoi = roi
    }

    internal suspend fun bindSession(
        lifecycleOwner: LifecycleOwner,
        scope: CoroutineScope,
        config: ScanConfig,
        decoder: BarcodeDecoder?,
        callbacks: SessionCallbacks,
    ) {
        unbindSession()
        activeConfig = config
        activeCallbacks = callbacks

        val resolvedDecoder = decoder ?: BarcodeDecoderRegistry.createByClassName(config.decoderFactoryClassName)
        activeDecoder = resolvedDecoder
        ownsDecoder = decoder == null

        val autoZoomController = configureAutoZoom(scope, config, resolvedDecoder)
        val analyzer = BarcodeFrameAnalyzer(
            config = config,
            decoder = resolvedDecoder,
            callbacks = createAnalyzerCallbacks(scope, config, callbacks),
            autoZoomController = autoZoomController,
        )
        activeAnalyzer = analyzer

        val surfaceProvider = Preview.SurfaceProvider { request ->
            _surfaceRequest.value = request
        }
        val bindRequest = CameraSessionController.BindRequest(
            lifecycleOwner = lifecycleOwner,
            surfaceProvider = surfaceProvider,
            analyzer = analyzer,
            engineName = resolvedDecoder.name,
            resolutionMode = config.resolutionMode,
            cameraSelector = CameraSessionController.resolveCameraSelector(config.lensFacing),
        )
        val result = cameraController.bind(bindRequest)
        if (result.isFailure) {
            val detail = result.exceptionOrNull()?.message ?: "相机初始化失败"
            Log.e(TAG, "Compose 相机绑定失败: $detail", result.exceptionOrNull())
            callbacks.onError(ScanError.CameraUnavailable(detail))
        }
    }

    private fun configureAutoZoom(
        scope: CoroutineScope,
        config: ScanConfig,
        decoder: BarcodeDecoder,
    ): AutoZoomController {
        val autoZoomController = AutoZoomController(
            enabled = config.autoZoomEnabled,
            maxAutoZoomRatio = config.maxAutoZoomRatio,
        )
        cameraController.attachAutoZoomController(autoZoomController)
        if (config.autoZoomEnabled) {
            decoder.setZoomSuggestionListener(config.maxAutoZoomRatio) { suggestedRatio ->
                scope.launch(Dispatchers.Main) {
                    cameraController.applyEngineZoomSuggestion(suggestedRatio)
                }
            }
        } else {
            decoder.setZoomSuggestionListener(listener = null)
        }
        return autoZoomController
    }

    private fun createAnalyzerCallbacks(
        scope: CoroutineScope,
        config: ScanConfig,
        callbacks: SessionCallbacks,
    ): BarcodeAnalyzerCallbacks {
        return BarcodeAnalyzerCallbacks(
            roiProvider = { currentRoi },
            onBarcodeDetected = { barcodeData ->
                scope.launch(Dispatchers.Main) {
                    deliverDetectedBarcode(scope, config, callbacks, barcodeData)
                }
            },
            onFrameTracked = { frameResult, isScannedCheck ->
                _trackedBarcodes.value = mapFrameToViewport(frameResult, isScannedCheck)
            },
            onMultiBarcodesDetected = { frameResult ->
                val mapped = mapFrameToViewport(frameResult) { item -> false }
                if (mapped.size >= 2) {
                    _frozenBarcodes.value = mapped
                } else {
                    mapped.firstOrNull()?.data?.let { single ->
                        scope.launch(Dispatchers.Main) {
                            deliverDetectedBarcode(scope, config, callbacks, single)
                        }
                    }
                }
            },
            onLowLightChanged = { isLowLight ->
                cameraController.updateLowLight(isLowLight)
            },
            onAutoZoomRequested = { targetRatio ->
                scope.launch(Dispatchers.Main) {
                    cameraController.applyAutoZoomRatio(targetRatio)
                }
            },
            currentZoomProvider = { cameraController.getZoomSnapshot() },
        )
    }

    internal fun unbindSession() {
        confirmJob?.cancel()
        confirmJob = null
        _surfaceRequest.value = null
        _trackedBarcodes.value = emptyList()
        _frozenBarcodes.value = emptyList()
        activeCallbacks = null

        cameraController.unbind()
        activeAnalyzer?.pause()
        activeAnalyzer = null

        val decoder = activeDecoder
        activeDecoder = null
        if (ownsDecoder && decoder != null) {
            runCatching { decoder.close() }
                .onFailure { error ->
                    Log.e(TAG, "释放 Compose 内置解码器失败", error)
                }
        }
        ownsDecoder = false
    }

    internal fun release() {
        unbindSession()
        cameraController.close()
        feedbackManager.close()
    }

    private fun deliverDetectedBarcode(
        scope: CoroutineScope,
        config: ScanConfig,
        callbacks: SessionCallbacks,
        barcodeData: BarcodeData,
    ) {
        feedbackManager.notifySuccess(config.playBeep, config.vibrate, callbacks.hapticViewProvider())
        if (!config.continuousScan && config.singleCodeConfirmDelayMs > 0L) {
            confirmJob?.cancel()
            confirmJob = scope.launch(Dispatchers.Main) {
                delay(config.singleCodeConfirmDelayMs)
                callbacks.onBarcodeDetected(barcodeData)
            }
        } else {
            callbacks.onBarcodeDetected(barcodeData)
        }
    }

    private fun mapFrameToViewport(
        frameResult: BarcodeFrameResult,
        isAlreadyScanned: (BarcodeData) -> Boolean,
    ): List<TrackedBarcode> {
        val width = viewportWidthPx
        val height = viewportHeightPx
        if (width <= 0f || height <= 0f) {
            return emptyList()
        }
        return PreviewCoordinateMapper.mapFrameToTracked(
            frameResult = frameResult,
            viewport = PreviewCoordinateMapper.TrackingViewport(
                viewWidth = width,
                viewHeight = height,
                scaleMode = PreviewCoordinateMapper.ScaleMode.FILL_CENTER,
                minMarkerDistancePx = density * MIN_MARKER_GAP_DP,
                mirrorHorizontal = activeConfig.lensFacing == CameraLensFacing.FRONT,
            ),
            isAlreadyScannedProvider = isAlreadyScanned,
        )
    }

    internal class SessionCallbacks(
        val hapticViewProvider: () -> View?,
        val onBarcodeDetected: (BarcodeData) -> Unit,
        val onError: (ScanError) -> Unit,
    )

    companion object {
        private const val TAG = "BarcodeScannerState"
        private const val MIN_MARKER_GAP_DP = 54f
    }
}
