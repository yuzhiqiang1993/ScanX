package com.yzq.scanx.view

import android.content.Context
import android.graphics.Bitmap
import android.util.AttributeSet
import android.util.Log
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.camera.view.PreviewView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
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
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanError
import com.yzq.scanx.core.model.ScanOverlayStyle
import com.yzq.scanx.core.model.TrackedBarcode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 可独立内嵌到任意 Activity、Fragment 或 BottomSheet 的扫码视图组件
 *
 * 内置：
 * - CameraX 预览与分析（720p/1080p 可选）、点击对焦（带波纹指示）、双指缩放、双击 1x/2x 变焦；
 * - 远距离小码双层自动变焦（ML Kit 原生预放大 + 通用面积占比拉近）；
 * - iOS 风格实时贴附追踪框与点击确认模式；
 * - 同帧多码冻结快照与呼吸标点选择；
 * - 插件化 [ScannerOverlay] 覆盖层替换能力，支持业务完全自定义 UI。
 */
class BarcodeScannerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private val previewView: PreviewView
    private val frozenFrameView: ImageView
    private val overlayContainer: FrameLayout
    private val defaultOverlayView: ScanOverlayView

    private val cameraController = CameraSessionController(context)
    private val feedbackManager = ScanFeedbackManager(context)

    private var activeOverlay: ScannerOverlay
    private var activeConfig: ScanConfig = ScanConfig()
    private var activeDecoder: BarcodeDecoder? = null
    private var ownsDecoder: Boolean = false
    private var activeAnalyzer: BarcodeFrameAnalyzer? = null
    private var boundLifecycleOwner: LifecycleOwner? = null
    private var lifecycleObserver: DefaultLifecycleObserver? = null
    private var confirmDelayJob: Job? = null

    private var onBarcodeResultListener: ((BarcodeData) -> Unit)? = null
    private var onErrorListener: ((ScanError) -> Unit)? = null

    private val _trackedBarcodes = MutableStateFlow<List<TrackedBarcode>>(emptyList())

    /** 当前帧映射到视图坐标的实时追踪条码列表，供宿主自定义联动 UI 观察 */
    val trackedBarcodes: StateFlow<List<TrackedBarcode>> = _trackedBarcodes.asStateFlow()

    private val _isMultiCodeFrozen = MutableStateFlow(false)

    /** 当前是否处于多码同屏冻结选码态 */
    val isMultiCodeFrozen: StateFlow<Boolean> = _isMultiCodeFrozen.asStateFlow()

    /** 当前相机运行状态流（就绪、闪光灯、暗光、变焦与生效引擎） */
    val cameraState: StateFlow<CameraSessionState> = cameraController.state

    private val scaleGestureDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                cameraController.scaleZoomBy(detector.scaleFactor)
                activeAnalyzer?.notifyManualZoom()
                return true
            }
        },
    )

    private val tapGestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(event: MotionEvent): Boolean {
                val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                cameraController.focusAt(point)
                activeOverlay.onFocusIndicatorTriggered(event.x, event.y)
                return true
            }

            override fun onDoubleTap(event: MotionEvent): Boolean {
                if (activeConfig.doubleTapZoomEnabled) {
                    cameraController.toggleDoubleTapZoom()
                    activeAnalyzer?.notifyManualZoom()
                    return true
                }
                return false
            }
        },
    )

    init {
        LayoutInflater.from(context).inflate(R.layout.scanx_view_scanner, this, true)
        previewView = findViewById(R.id.scanxPreviewView)
        frozenFrameView = findViewById(R.id.scanxFrozenFrameView)
        overlayContainer = findViewById(R.id.scanxOverlayContainer)
        defaultOverlayView = findViewById(R.id.scanxOverlayView)
        activeOverlay = defaultOverlayView

        previewView.setOnTouchListener { view, event ->
            if (!_isMultiCodeFrozen.value) {
                scaleGestureDetector.onTouchEvent(event)
                tapGestureDetector.onTouchEvent(event)
            }
            if (event.action == MotionEvent.ACTION_UP) {
                view.performClick()
            }
            true
        }
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }

    /** 设置扫码结果监听 */
    fun setOnBarcodeResultListener(listener: ((BarcodeData) -> Unit)?) {
        onBarcodeResultListener = listener
    }

    /** 设置扫码错误监听 */
    fun setOnErrorListener(listener: ((ScanError) -> Unit)?) {
        onErrorListener = listener
    }

    /**
     * 替换为业务完全自定义的覆盖层 View（须实现 [ScannerOverlay] 协议）
     *
     * 替换后原有的取景框、贴附追踪、多码标点和对焦动效均交由自定义 View 接管。
     */
    fun setCustomOverlay(overlayView: View) {
        val overlay = overlayView as? ScannerOverlay ?: run {
            Log.e(TAG, "自定义覆盖层必须实现 ScannerOverlay 接口: ${overlayView.javaClass.name}")
            return
        }
        overlayContainer.removeAllViews()
        overlayContainer.addView(
            overlayView,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        activeOverlay = overlay
        activeOverlay.setOverlayStyle(activeConfig.overlayStyle)
        activeOverlay.setOnBarcodeTapListener { data ->
            handleTapConfirmedBarcode(data)
        }
    }

    /** 更新覆盖层视觉样式 */
    fun setOverlayStyle(style: ScanOverlayStyle) {
        activeConfig = activeConfig.copy(overlayStyle = style)
        activeOverlay.setOverlayStyle(style)
    }

    /** 控制覆盖层容器是否可见 */
    fun setShowDefaultOverlay(visible: Boolean) {
        overlayContainer.visibility = if (visible) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    /**
     * 绑定到宿主生命周期并启动相机扫描
     */
    @JvmOverloads
    fun bindToLifecycle(
        lifecycleOwner: LifecycleOwner,
        config: ScanConfig = ScanConfig(),
        decoder: BarcodeDecoder? = null,
        onResult: ((BarcodeData) -> Unit)? = null,
    ) {
        if (onResult != null) {
            onBarcodeResultListener = onResult
        }
        unbindCurrentSession()
        activeConfig = config
        activeOverlay.setOverlayStyle(config.overlayStyle)
        activeOverlay.setOnBarcodeTapListener { data ->
            handleTapConfirmedBarcode(data)
        }

        val resolvedDecoder = decoder ?: BarcodeDecoderRegistry.createByClassName(config.decoderFactoryClassName)
        activeDecoder = resolvedDecoder
        ownsDecoder = decoder == null

        val autoZoomController = configureAutoZoom(config, resolvedDecoder)
        val analyzer = BarcodeFrameAnalyzer(
            config = config,
            decoder = resolvedDecoder,
            callbacks = createAnalyzerCallbacks(lifecycleOwner, config),
            autoZoomController = autoZoomController,
        )
        activeAnalyzer = analyzer
        attachLifecycleObserver(lifecycleOwner)
        launchCameraBind(lifecycleOwner, analyzer, resolvedDecoder.name, config)
    }

    private fun configureAutoZoom(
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
                post { cameraController.applyEngineZoomSuggestion(suggestedRatio) }
            }
        } else {
            decoder.setZoomSuggestionListener(listener = null)
        }
        return autoZoomController
    }

    private fun launchCameraBind(
        lifecycleOwner: LifecycleOwner,
        analyzer: BarcodeFrameAnalyzer,
        engineName: String,
        config: ScanConfig,
    ) {
        lifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
            val request = CameraSessionController.BindRequest(
                lifecycleOwner = lifecycleOwner,
                surfaceProvider = previewView.surfaceProvider,
                analyzer = analyzer,
                engineName = engineName,
                resolutionMode = config.resolutionMode,
                cameraSelector = CameraSessionController.resolveCameraSelector(config.lensFacing),
            )
            val result = cameraController.bind(request)
            if (result.isFailure) {
                val detail = result.exceptionOrNull()?.message ?: "相机启动失败"
                Log.e(TAG, "绑定扫码相机失败: $detail", result.exceptionOrNull())
                onErrorListener?.invoke(ScanError.CameraUnavailable(detail))
            }
        }
    }

    /** 切换手电筒状态 */
    fun toggleTorch(): Boolean = cameraController.toggleTorch()

    /** 显式设置手电筒开关 */
    fun setTorchEnabled(enabled: Boolean): Boolean = cameraController.setTorchEnabled(enabled)

    /** 设置变焦倍率 */
    fun setZoomRatio(zoomRatio: Float) {
        cameraController.setZoomRatio(zoomRatio)
    }

    /** 暂停解码与扫描线动画（保留相机画面） */
    fun pauseScanning() {
        activeAnalyzer?.pause()
        activeOverlay.pauseAnimation()
    }

    /** 恢复解码与扫描线动画，并退出可能存在的多码冻结态 */
    fun resumeScanning() {
        clearMultiCodeFreeze()
        activeAnalyzer?.resume()
        activeOverlay.resumeAnimation()
    }

    /** 清空连续扫码去重历史记录（常用于会话唯一模式盘点重置） */
    fun resetDeduplication() {
        activeAnalyzer?.resetDeduplication()
    }

    /**
     * 截取当前相机预览画面快照，便于业务方在扫码成功后自行留档、打水印或上传
     *
     * 仅在主动调用时从预览视图读取位图，零常驻内存开销，无需额外存储权限。
     */
    fun capturePreviewSnapshot(): Bitmap? = previewView.bitmap

    /** 主动释放相机、解码器及反馈资源 */
    fun release() {
        unbindCurrentSession()
        cameraController.close()
        feedbackManager.close()
    }

    private fun createAnalyzerCallbacks(
        lifecycleOwner: LifecycleOwner,
        config: ScanConfig,
    ): BarcodeAnalyzerCallbacks {
        return BarcodeAnalyzerCallbacks(
            roiProvider = { activeOverlay.getFramingRectNormalized() },
            onBarcodeDetected = { barcodeData ->
                lifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                    deliverDetectedBarcode(lifecycleOwner, config, barcodeData)
                }
            },
            onFrameTracked = { frameResult, isScannedCheck ->
                post {
                    val mapped = mapFrameToOverlaySpace(frameResult, isScannedCheck)
                    _trackedBarcodes.value = mapped
                    activeOverlay.onTrackedBarcodesUpdated(mapped, config.interactionMode)
                }
            },
            onMultiBarcodesDetected = { frameResult ->
                lifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                    enterMultiCodeFreeze(frameResult)
                }
            },
            onLowLightChanged = { isLowLight ->
                cameraController.updateLowLight(isLowLight)
            },
            onAutoZoomRequested = { targetRatio ->
                post { cameraController.applyAutoZoomRatio(targetRatio) }
            },
            currentZoomProvider = { cameraController.getZoomSnapshot() },
        )
    }

    private fun deliverDetectedBarcode(
        lifecycleOwner: LifecycleOwner,
        config: ScanConfig,
        barcodeData: BarcodeData,
    ) {
        feedbackManager.notifySuccess(config.playBeep, config.vibrate, this)
        val matchedTracked = _trackedBarcodes.value.firstOrNull { tracked ->
            tracked.data.content == barcodeData.content && tracked.data.format == barcodeData.format
        }
        if (matchedTracked != null) {
            activeOverlay.onSingleCodeConfirmed(matchedTracked)
        }
        if (!config.continuousScan && config.singleCodeConfirmDelayMs > 0L) {
            confirmDelayJob?.cancel()
            confirmDelayJob = lifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                delay(config.singleCodeConfirmDelayMs)
                onBarcodeResultListener?.invoke(barcodeData)
            }
        } else {
            onBarcodeResultListener?.invoke(barcodeData)
        }
    }

    private fun handleTapConfirmedBarcode(data: BarcodeData) {
        feedbackManager.notifySuccess(activeConfig.playBeep, activeConfig.vibrate, this)
        if (!activeConfig.continuousScan) {
            activeAnalyzer?.pause()
        }
        onBarcodeResultListener?.invoke(data)
    }

    private fun enterMultiCodeFreeze(frameResult: BarcodeFrameResult) {
        val mapped = mapFrameToOverlaySpace(frameResult) { item -> false }
        if (mapped.size < 2) {
            mapped.firstOrNull()?.data?.let { single ->
                feedbackManager.notifySuccess(activeConfig.playBeep, activeConfig.vibrate, this)
                onBarcodeResultListener?.invoke(single)
            }
            return
        }
        val snapshot = previewView.bitmap
        if (snapshot != null) {
            frozenFrameView.setImageBitmap(snapshot)
            frozenFrameView.visibility = View.VISIBLE
        }
        _isMultiCodeFrozen.value = true
        activeOverlay.onMultiBarcodesFrozen(
            barcodes = mapped,
            onSelect = { selectedData ->
                feedbackManager.notifySuccess(activeConfig.playBeep, activeConfig.vibrate, this)
                clearMultiCodeFreeze()
                onBarcodeResultListener?.invoke(selectedData)
            },
            onRescan = {
                resumeScanning()
            },
        )
    }

    private fun clearMultiCodeFreeze() {
        _isMultiCodeFrozen.value = false
        frozenFrameView.visibility = View.GONE
        frozenFrameView.setImageDrawable(null)
        activeOverlay.onClearFrozenSelection()
    }

    private fun mapFrameToOverlaySpace(
        frameResult: BarcodeFrameResult,
        isAlreadyScanned: (BarcodeData) -> Boolean,
    ): List<TrackedBarcode> {
        val viewWidth = previewView.width.toFloat()
        val viewHeight = previewView.height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f) {
            return emptyList()
        }
        return PreviewCoordinateMapper.mapFrameToTracked(
            frameResult = frameResult,
            viewport = PreviewCoordinateMapper.TrackingViewport(
                viewWidth = viewWidth,
                viewHeight = viewHeight,
                scaleMode = PreviewCoordinateMapper.ScaleMode.FILL_CENTER,
                minMarkerDistancePx = resources.displayMetrics.density * MIN_MARKER_GAP_DP,
                mirrorHorizontal = activeConfig.lensFacing == CameraLensFacing.FRONT,
            ),
            isAlreadyScannedProvider = isAlreadyScanned,
        )
    }

    private fun attachLifecycleObserver(lifecycleOwner: LifecycleOwner) {
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                if (!_isMultiCodeFrozen.value) {
                    activeOverlay.resumeAnimation()
                }
            }

            override fun onPause(owner: LifecycleOwner) {
                activeOverlay.pauseAnimation()
            }

            override fun onDestroy(owner: LifecycleOwner) {
                unbindCurrentSession()
            }
        }
        boundLifecycleOwner = lifecycleOwner
        lifecycleObserver = observer
        lifecycleOwner.lifecycle.addObserver(observer)
    }

    private fun unbindCurrentSession() {
        confirmDelayJob?.cancel()
        confirmDelayJob = null
        clearMultiCodeFreeze()
        _trackedBarcodes.value = emptyList()

        val owner = boundLifecycleOwner
        val observer = lifecycleObserver
        if (owner != null && observer != null) {
            owner.lifecycle.removeObserver(observer)
        }
        boundLifecycleOwner = null
        lifecycleObserver = null

        cameraController.unbind()
        activeAnalyzer?.pause()
        activeAnalyzer = null

        val decoder = activeDecoder
        activeDecoder = null
        if (ownsDecoder && decoder != null) {
            runCatching { decoder.close() }
                .onFailure { error ->
                    Log.e(TAG, "关闭内置解码器失败", error)
                }
        }
        ownsDecoder = false
    }

    companion object {
        private const val TAG = "BarcodeScannerView"
        private const val MIN_MARKER_GAP_DP = 54f
    }
}
