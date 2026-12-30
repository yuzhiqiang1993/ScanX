package com.yzq.zxing.compose

import android.content.Context
import android.util.Log
import android.view.View
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.LifecycleOwner
import com.yzq.zxing.core.camera.BarcodeFrameAnalyzer
import com.yzq.zxing.core.camera.CameraSessionController
import com.yzq.zxing.core.camera.CameraSessionState
import com.yzq.zxing.core.decoder.BarcodeDecoder
import com.yzq.zxing.core.decoder.BarcodeDecoderRegistry
import com.yzq.zxing.core.feedback.ScanFeedbackManager
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.NormalizedRect
import com.yzq.zxing.core.model.ScanConfig
import com.yzq.zxing.core.model.ScanError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Jetpack Compose 原生扫码组件的状态持有者与控制器
 *
 * 复用 `zxing-core` 的 [CameraSessionController]，向上以响应式 [StateFlow] 输出
 * [SurfaceRequest] 与 [CameraSessionState]，供 `CameraXViewfinder` 零 `AndroidView` 套壳渲染。
 */
@Stable
class BarcodeScannerState internal constructor(
    context: Context,
) {

    private val cameraController = CameraSessionController(context)
    private val feedbackManager = ScanFeedbackManager(context)

    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)

    /** 供 `CameraXViewfinder` 渲染的实时预览流请求 */
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    /** 相机与扫描实时状态（闪光灯、暗光、变焦倍率、生效引擎） */
    val cameraState: StateFlow<CameraSessionState> = cameraController.state

    @Volatile
    private var currentRoi: NormalizedRect = NormalizedRect.FULL
    private var activeAnalyzer: BarcodeFrameAnalyzer? = null
    private var activeDecoder: BarcodeDecoder? = null
    private var ownsDecoder: Boolean = false

    /** 切换手电筒状态 */
    fun toggleTorch(): Boolean = cameraController.toggleTorch()

    /** 显式设置手电筒状态 */
    fun setTorchEnabled(enabled: Boolean): Boolean = cameraController.setTorchEnabled(enabled)

    /** 缩放变焦（通常由双指缩放手势驱动） */
    fun scaleZoomBy(scaleFactor: Float) {
        cameraController.scaleZoomBy(scaleFactor)
    }

    /** 设置绝对变焦倍率 */
    fun setZoomRatio(zoomRatio: Float) {
        cameraController.setZoomRatio(zoomRatio)
    }

    /** 暂停条码帧解析 */
    fun pauseScanning() {
        activeAnalyzer?.pause()
    }

    /** 恢复条码帧解析 */
    fun resumeScanning() {
        activeAnalyzer?.resume()
    }

    /** 触发指定归一化表面坐标的单点对焦与测光 */
    fun focusAtSurfacePoint(surfaceOffset: Offset, surfaceWidth: Float, surfaceHeight: Float) {
        if (surfaceWidth <= 0f || surfaceHeight <= 0f) {
            return
        }
        val factory = SurfaceOrientedMeteringPointFactory(surfaceWidth, surfaceHeight)
        val point = factory.createPoint(surfaceOffset.x, surfaceOffset.y)
        cameraController.focusAt(point)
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

        val resolvedDecoder = decoder ?: BarcodeDecoderRegistry.createByClassName(config.decoderFactoryClassName)
        activeDecoder = resolvedDecoder
        ownsDecoder = decoder == null

        val analyzer = BarcodeFrameAnalyzer(
            config = config,
            decoder = resolvedDecoder,
            roiProvider = { currentRoi },
            onBarcodeDetected = { barcodeData ->
                scope.launch(Dispatchers.Main) {
                    feedbackManager.notifySuccess(config.playBeep, config.vibrate, callbacks.hapticViewProvider())
                    callbacks.onBarcodeDetected(barcodeData)
                }
            },
            onLowLightChanged = { isLowLight ->
                cameraController.updateLowLight(isLowLight)
            },
        )
        activeAnalyzer = analyzer

        val surfaceProvider = Preview.SurfaceProvider { request ->
            _surfaceRequest.value = request
        }
        val result = cameraController.bind(
            lifecycleOwner = lifecycleOwner,
            surfaceProvider = surfaceProvider,
            analyzer = analyzer,
            engineName = resolvedDecoder.name,
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA,
        )
        if (result.isFailure) {
            val detail = result.exceptionOrNull()?.message ?: "相机初始化失败"
            Log.e(TAG, "Compose 相机绑定失败: $detail", result.exceptionOrNull())
            callbacks.onError(ScanError.CameraUnavailable(detail))
        }
    }

    internal fun unbindSession() {
        _surfaceRequest.value = null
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

    internal class SessionCallbacks(
        val hapticViewProvider: () -> View?,
        val onBarcodeDetected: (BarcodeData) -> Unit,
        val onError: (ScanError) -> Unit,
    )

    companion object {
        private const val TAG = "BarcodeScannerState"
    }
}
