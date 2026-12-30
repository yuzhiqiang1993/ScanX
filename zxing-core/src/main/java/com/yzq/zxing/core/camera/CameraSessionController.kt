package com.yzq.zxing.core.camera

import android.content.Context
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
import com.yzq.zxing.core.BuildConfig
import com.yzq.zxing.core.model.ZxingException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.Closeable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * 统一的 CameraX 会话控制器，同时为 View（PreviewView）和 Compose（CameraXViewfinder）复用
 *
 * 负责绑定 Preview + ImageAnalysis、监听硬件手电筒状态与变焦状态、支持点击对焦与双指缩放，
 * 并在释放时安全清理分析线程与 LiveData 观察者。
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

    /**
     * 绑定 CameraX 预览与帧分析用例到指定生命周期
     *
     * @param lifecycleOwner 宿主生命周期
     * @param surfaceProvider 预览 Surface 提供器（View 传 `PreviewView.surfaceProvider`，Compose 传 `SurfaceRequest` 回调）
     * @param analyzer 帧条码分析器
     * @param engineName 当前解码引擎名称，写入 [CameraSessionState.activeEngineName]
     * @param cameraSelector 摄像头选择器，默认后置摄像头
     */
    suspend fun bind(
        lifecycleOwner: LifecycleOwner,
        surfaceProvider: Preview.SurfaceProvider,
        analyzer: ImageAnalysis.Analyzer,
        engineName: String,
        cameraSelector: CameraSelector = CameraSelector.DEFAULT_BACK_CAMERA,
    ): Result<Unit> {
        val provider = awaitCameraProvider().getOrElse { error ->
            return Result.failure(error)
        }
        cameraProvider = provider
        detachObservers()

        val preview = Preview.Builder()
            .build()
            .apply {
                setSurfaceProvider(surfaceProvider)
            }

        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    PREFERRED_ANALYSIS_SIZE,
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                )
            )
            .build()

        val imageAnalysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .apply {
                setAnalyzer(analysisExecutor, analyzer)
            }

        val bindResult = runCatching {
            provider.unbindAll()
            provider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageAnalysis)
        }.onFailure { error ->
            Log.e(TAG, "绑定 CameraX 用例失败", error)
        }

        val camera = bindResult.getOrElse { error ->
            return Result.failure(ZxingException.CameraBindFailed("相机绑定失败", error))
        }

        boundCamera = camera
        attachObservers(lifecycleOwner, camera, engineName)
        return Result.success(Unit)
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

    /** 按比例倍率缩放（通常由双指缩放手势 scaleFactor 驱动） */
    fun scaleZoomBy(scaleFactor: Float) {
        val camera = boundCamera ?: return
        val zoomState = camera.cameraInfo.zoomState.value ?: return
        val targetRatio = (zoomState.zoomRatio * scaleFactor)
            .coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        camera.cameraControl.setZoomRatio(targetRatio)
    }

    /** 设置线性变焦进度，范围 [0f, 1f] */
    fun setLinearZoom(linearZoom: Float) {
        val camera = boundCamera ?: return
        camera.cameraControl.setLinearZoom(linearZoom.coerceIn(0f, 1f))
    }

    /** 设置具体变焦倍率 */
    fun setZoomRatio(zoomRatio: Float) {
        val camera = boundCamera ?: return
        val zoomState = camera.cameraInfo.zoomState.value ?: return
        val clamped = zoomRatio.coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        camera.cameraControl.setZoomRatio(clamped)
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
                                Result.failure(ZxingException.CameraBindFailed("相机服务不可用", error))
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

        private const val ANALYSIS_THREAD_NAME = "zxing-frame-analyzer"
        private const val AUTO_CANCEL_FOCUS_SECONDS = 3L
        private val PREFERRED_ANALYSIS_SIZE = Size(1280, 720)
    }
}
