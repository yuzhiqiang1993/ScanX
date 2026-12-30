package com.yzq.scanx.core.camera

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.MeteringPoint
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.yzq.scanx.core.BuildConfig
import com.yzq.scanx.core.model.AnalysisResolutionMode
import com.yzq.scanx.core.model.CameraLensFacing
import com.yzq.scanx.core.model.ScanXException
import java.io.Closeable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * 统一的 CameraX 会话控制器，同时为 View（PreviewView）和 Compose（CameraXViewfinder）复用
 *
 * 负责绑定 Preview + ImageAnalysis（支持 720p/1080p 档位）、监听硬件手电筒与变焦状态、
 * 点击对焦、双指缩放、双击 1x/2x 快速变焦及自动变焦协同。
 */
class CameraSessionController(
    context: Context,
) : Closeable {

    private val appContext: Context = context.applicationContext
    private val mainExecutor = ContextCompat.getMainExecutor(appContext)
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, ANALYSIS_THREAD_NAME).apply {
            isDaemon = true
        }
    }

    private val _state = MutableStateFlow(CameraSessionState())

    /** 对外暴露的相机只读状态流 */
    val state: StateFlow<CameraSessionState> = _state.asStateFlow()

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var torchObserver: Observer<Int>? = null
    private var zoomObserver: Observer<androidx.camera.core.ZoomState>? = null
    private var autoZoomController: AutoZoomController? = null

    /**
     * 相机绑定参数封装，集中描述预览、分析用例与分辨率档位
     */
    data class BindRequest(
        val lifecycleOwner: LifecycleOwner,
        val surfaceProvider: Preview.SurfaceProvider,
        val analyzer: ImageAnalysis.Analyzer,
        val engineName: String,
        val resolutionMode: AnalysisResolutionMode = AnalysisResolutionMode.BALANCED,
        val cameraSelector: CameraSelector = CameraSelector.DEFAULT_BACK_CAMERA,
    )

    /**
     * 绑定 CameraX 预览与帧分析用例到指定生命周期
     */
    suspend fun bind(request: BindRequest): Result<Unit> {
        val provider = awaitCameraProvider().getOrElse { error ->
            return Result.failure(error)
        }
        cameraProvider = provider
        detachObservers()

        val preview = buildPreview(request.surfaceProvider)
        val imageAnalysis = buildImageAnalysis(request.resolutionMode, request.analyzer)

        val bindResult = runCatching {
            provider.unbindAll()
            provider.bindToLifecycle(
                request.lifecycleOwner,
                request.cameraSelector,
                preview,
                imageAnalysis,
            )
        }.onFailure { error ->
            Log.e(TAG, "绑定 CameraX 用例失败", error)
        }

        val camera = bindResult.getOrElse { error ->
            return Result.failure(ScanXException.CameraBindFailed("相机绑定失败", error))
        }

        boundCamera = camera
        attachObservers(request.lifecycleOwner, camera, request.engineName)
        return Result.success(Unit)
    }

    private fun buildPreview(surfaceProvider: Preview.SurfaceProvider): Preview {
        return Preview.Builder()
            .build()
            .apply {
                setSurfaceProvider(surfaceProvider)
            }
    }

    private fun buildImageAnalysis(
        resolutionMode: AnalysisResolutionMode,
        analyzer: ImageAnalysis.Analyzer,
    ): ImageAnalysis {
        val preferredSize = Size(resolutionMode.preferredWidth, resolutionMode.preferredHeight)
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    preferredSize,
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                )
            )
            .build()
        return ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .apply {
                setAnalyzer(analysisExecutor, analyzer)
            }
    }

    /** 关联自动变焦控制器，便于用户手动缩放时自动让权以及处理引擎原生的变焦建议 */
    fun attachAutoZoomController(controller: AutoZoomController?) {
        autoZoomController = controller
    }

    /** 获取当前（当前倍率, 最小倍率, 最大倍率）快照 */
    fun getZoomSnapshot(): Triple<Float, Float, Float> {
        val zoom = boundCamera?.cameraInfo?.zoomState?.value
        return if (zoom != null) {
            Triple(zoom.zoomRatio, zoom.minZoomRatio, zoom.maxZoomRatio)
        } else {
            val current = _state.value
            Triple(current.zoomRatio, current.minZoomRatio, current.maxZoomRatio)
        }
    }

    /** 切换手电筒开关 */
    fun toggleTorch(): Boolean {
        val target = !_state.value.isTorchEnabled
        return setTorchEnabled(target)
    }

    /** 显式设置手电筒开关状态 */
    fun setTorchEnabled(enabled: Boolean): Boolean {
        val camera = boundCamera ?: return false
        if (!camera.cameraInfo.hasFlashUnit()) {
            return false
        }
        camera.cameraControl.enableTorch(enabled)
        return true
    }

    /** 按比例倍率缩放（通常由双指缩放手势 scaleFactor 驱动，自动通知自动变焦让权） */
    fun scaleZoomBy(scaleFactor: Float) {
        val camera = boundCamera ?: return
        val zoomState = camera.cameraInfo.zoomState.value ?: return
        autoZoomController?.onManualZoomInteraction(SystemClock.elapsedRealtime())
        val targetRatio = (zoomState.zoomRatio * scaleFactor)
            .coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        camera.cameraControl.setZoomRatio(targetRatio)
    }

    /** 双击预览画面在 1x 与 2x 之间快速切换 */
    fun toggleDoubleTapZoom(): Float {
        val camera = boundCamera ?: return 1f
        val zoomState = camera.cameraInfo.zoomState.value ?: return 1f
        autoZoomController?.onManualZoomInteraction(SystemClock.elapsedRealtime())
        val targetRatio = if (zoomState.zoomRatio > DOUBLE_TAP_RESET_THRESHOLD) {
            zoomState.minZoomRatio.coerceAtLeast(1f)
        } else {
            DOUBLE_TAP_ZOOM_RATIO.coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        }
        camera.cameraControl.setZoomRatio(targetRatio)
        return targetRatio
    }

    /** 响应引擎原生变焦建议（例如 ML Kit 17.3 ZoomSuggestionOptions） */
    fun applyEngineZoomSuggestion(suggestedRatio: Float) {
        val controller = autoZoomController ?: return
        val (current, minZoom, maxZoom) = getZoomSnapshot()
        val approved = controller.evaluateEngineSuggestion(
            suggestedRatio = suggestedRatio,
            currentRatio = current,
            minZoomRatio = minZoom,
            maxZoomRatio = maxZoom,
            nowElapsedMs = SystemClock.elapsedRealtime(),
        )
        if (approved != null) {
            setZoomRatioInternal(approved)
        }
    }

    /** 直接执行自动变焦控制器批准的目标倍率（不触发手动让权） */
    fun applyAutoZoomRatio(targetRatio: Float) {
        setZoomRatioInternal(targetRatio)
    }

    /** 设置线性变焦进度，范围 [0f, 1f] */
    fun setLinearZoom(linearZoom: Float) {
        val camera = boundCamera ?: return
        autoZoomController?.onManualZoomInteraction(SystemClock.elapsedRealtime())
        camera.cameraControl.setLinearZoom(linearZoom.coerceIn(0f, 1f))
    }

    /** 设置具体变焦倍率 */
    fun setZoomRatio(zoomRatio: Float) {
        autoZoomController?.onManualZoomInteraction(SystemClock.elapsedRealtime())
        setZoomRatioInternal(zoomRatio)
    }

    /** 触发单点自动对焦与测光，3 秒后自动恢复连续对焦 */
    fun focusAt(meteringPoint: MeteringPoint) {
        val camera = boundCamera ?: return
        val action = FocusMeteringAction.Builder(
            meteringPoint,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
        )
            .setAutoCancelDuration(AUTO_CANCEL_FOCUS_SECONDS, TimeUnit.SECONDS)
            .build()
        camera.cameraControl.startFocusAndMetering(action)
    }

    /** 更新暗光状态标记（由帧分析器回调驱动） */
    fun updateLowLight(isLowLight: Boolean) {
        _state.update { current ->
            if (current.isLowLight == isLowLight) {
                current
            } else {
                current.copy(isLowLight = isLowLight)
            }
        }
    }

    /** 解绑所有相机用例但保留控制器复用能力 */
    fun unbind() {
        detachObservers()
        autoZoomController = null
        runCatching {
            cameraProvider?.unbindAll()
        }.onFailure { error ->
            Log.e(TAG, "解绑 CameraX 失败", error)
        }
        boundCamera = null
        _state.update { current ->
            current.copy(
                isCameraReady = false,
                isTorchEnabled = false,
                isLowLight = false,
            )
        }
    }

    override fun close() {
        unbind()
        analysisExecutor.shutdown()
    }

    private fun setZoomRatioInternal(zoomRatio: Float) {
        val camera = boundCamera ?: return
        val zoomState = camera.cameraInfo.zoomState.value ?: return
        val clamped = zoomRatio.coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        camera.cameraControl.setZoomRatio(clamped)
    }

    private fun attachObservers(
        lifecycleOwner: LifecycleOwner,
        camera: Camera,
        engineName: String,
    ) {
        val hasFlash = camera.cameraInfo.hasFlashUnit()
        val initialZoom = camera.cameraInfo.zoomState.value
        _state.update { current ->
            current.copy(
                isCameraReady = true,
                hasFlashUnit = hasFlash,
                isTorchEnabled = false,
                zoomRatio = initialZoom?.zoomRatio ?: 1f,
                minZoomRatio = initialZoom?.minZoomRatio ?: 1f,
                maxZoomRatio = initialZoom?.maxZoomRatio ?: 1f,
                activeEngineName = engineName,
            )
        }

        val nextTorchObserver = Observer<Int> { torchState ->
            val enabled = torchState == androidx.camera.core.TorchState.ON
            _state.update { current -> current.copy(isTorchEnabled = enabled) }
        }
        torchObserver = nextTorchObserver
        camera.cameraInfo.torchState.observe(lifecycleOwner, nextTorchObserver)

        val nextZoomObserver = Observer<androidx.camera.core.ZoomState> { zoomState ->
            _state.update { current ->
                current.copy(
                    zoomRatio = zoomState.zoomRatio,
                    minZoomRatio = zoomState.minZoomRatio,
                    maxZoomRatio = zoomState.maxZoomRatio,
                )
            }
        }
        zoomObserver = nextZoomObserver
        camera.cameraInfo.zoomState.observe(lifecycleOwner, nextZoomObserver)

        if (LOG_ENABLE) {
            Log.i(TAG, "CameraX 绑定成功: engine=$engineName, hasFlash=$hasFlash")
        }
    }

    private fun detachObservers() {
        val camera = boundCamera ?: return
        torchObserver?.let { observer ->
            camera.cameraInfo.torchState.removeObserver(observer)
        }
        zoomObserver?.let { observer ->
            camera.cameraInfo.zoomState.removeObserver(observer)
        }
        torchObserver = null
        zoomObserver = null
    }

    private suspend fun awaitCameraProvider(): Result<ProcessCameraProvider> {
        val existing = cameraProvider
        if (existing != null) {
            return Result.success(existing)
        }
        return suspendCancellableCoroutine { continuation ->
            val future = ProcessCameraProvider.getInstance(appContext)
            future.addListener(
                {
                    if (!continuation.isActive) {
                        return@addListener
                    }
                    val result = runCatching { future.get() }
                        .onFailure { error ->
                            Log.e(TAG, "获取 ProcessCameraProvider 失败", error)
                        }
                        .fold(
                            onSuccess = { provider -> Result.success(provider) },
                            onFailure = { error ->
                                Result.failure(ScanXException.CameraBindFailed("相机服务不可用", error))
                            },
                        )
                    continuation.resume(result)
                },
                mainExecutor,
            )
        }
    }

    companion object {
        private const val TAG = "CameraSessionController"
        private val LOG_ENABLE = BuildConfig.DEBUG

        private const val ANALYSIS_THREAD_NAME = "scanx-frame-analyzer"
        private const val AUTO_CANCEL_FOCUS_SECONDS = 3L
        private const val DOUBLE_TAP_ZOOM_RATIO = 2.0f
        private const val DOUBLE_TAP_RESET_THRESHOLD = 1.45f

        /** 将 [CameraLensFacing] 映射为对应的 CameraX [CameraSelector] */
        fun resolveCameraSelector(lensFacing: CameraLensFacing): CameraSelector {
            return when (lensFacing) {
                CameraLensFacing.BACK -> CameraSelector.DEFAULT_BACK_CAMERA
                CameraLensFacing.FRONT -> CameraSelector.DEFAULT_FRONT_CAMERA
            }
        }
    }
}
