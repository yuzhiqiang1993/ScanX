package com.yzq.zxing.view

import android.content.Context
import android.util.AttributeSet
import android.util.Log
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.FrameLayout
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.yzq.zxing.core.camera.BarcodeFrameAnalyzer
import com.yzq.zxing.core.camera.CameraSessionController
import com.yzq.zxing.core.camera.CameraSessionState
import com.yzq.zxing.core.decoder.BarcodeDecoder
import com.yzq.zxing.core.decoder.BarcodeDecoderRegistry
import com.yzq.zxing.core.feedback.ScanFeedbackManager
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.ScanConfig
import com.yzq.zxing.core.model.ScanError
import com.yzq.zxing.core.model.ScanOverlayStyle
import com.yzq.zxing.view.databinding.ZxingViewScannerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 可独立内嵌到任意 Activity、Fragment 或 BottomSheet 的扫码视图组件
 *
 * 内部整合 CameraX 预览、点击对焦、双指缩放、可插拔解码器、音频/触觉反馈与扫描框动画，
 * 宿主只需调用 [bindToLifecycle] 即可零拷贝完成扫码集成。
 */
class BarcodeScannerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private val binding: ZxingViewScannerBinding =
        ZxingViewScannerBinding.inflate(LayoutInflater.from(context), this)
    private val cameraController = CameraSessionController(context)
    private val feedbackManager = ScanFeedbackManager(context)

    private var activeDecoder: BarcodeDecoder? = null
    private var ownsDecoder: Boolean = false
    private var activeAnalyzer: BarcodeFrameAnalyzer? = null
    private var boundLifecycleOwner: LifecycleOwner? = null
    private var lifecycleObserver: DefaultLifecycleObserver? = null

    private var onBarcodeResultListener: ((BarcodeData) -> Unit)? = null
    private var onErrorListener: ((ScanError) -> Unit)? = null

    /** 当前相机运行状态流（就绪、闪光灯、暗光、变焦与生效引擎） */
    val cameraState: StateFlow<CameraSessionState> = cameraController.state

    private val scaleGestureDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                cameraController.scaleZoomBy(detector.scaleFactor)
                return true
            }
        },
    )

    private val tapGestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(event: MotionEvent): Boolean {
                val point = binding.zxingPreviewView.meteringPointFactory.createPoint(event.x, event.y)
                cameraController.focusAt(point)
                return true
            }
        },
    )

    init {
        binding.zxingPreviewView.setOnTouchListener { view, event ->
            scaleGestureDetector.onTouchEvent(event)
            tapGestureDetector.onTouchEvent(event)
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

    /** 更新默认取景框样式 */
    fun setOverlayStyle(style: ScanOverlayStyle) {
        binding.zxingOverlayView.setOverlayStyle(style)
    }

    /** 控制内置取景框是否显示（自定义外部遮罩时可设为 false） */
    fun setShowDefaultOverlay(visible: Boolean) {
        binding.zxingOverlayView.visibility = if (visible) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    /**
     * 绑定到宿主生命周期并启动相机扫描
     *
     * @param lifecycleOwner 宿主 Activity 或 Fragment 的 viewLifecycleOwner
     * @param config 扫码配置
     * @param decoder 可选自定义解码引擎；为 null 时按 [ScanConfig.decoderFactoryClassName] 或 SPI 自动装配
     * @param onResult 扫码成功回调（主线程回调）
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
        binding.zxingOverlayView.setOverlayStyle(config.overlayStyle)

        val resolvedDecoder = decoder ?: BarcodeDecoderRegistry.createByClassName(config.decoderFactoryClassName)
        activeDecoder = resolvedDecoder
        ownsDecoder = decoder == null

        val analyzer = BarcodeFrameAnalyzer(
            config = config,
            decoder = resolvedDecoder,
            roiProvider = { binding.zxingOverlayView.getFramingRectNormalized() },
            onBarcodeDetected = { barcodeData ->
                lifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                    feedbackManager.notifySuccess(config.playBeep, config.vibrate, this@BarcodeScannerView)
                    onBarcodeResultListener?.invoke(barcodeData)
                }
            },
            onLowLightChanged = { isLowLight ->
                cameraController.updateLowLight(isLowLight)
            },
        )
        activeAnalyzer = analyzer
        attachLifecycleObserver(lifecycleOwner)

        lifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
            val result = cameraController.bind(
                lifecycleOwner = lifecycleOwner,
                surfaceProvider = binding.zxingPreviewView.surfaceProvider,
                analyzer = analyzer,
                engineName = resolvedDecoder.name,
            )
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
        binding.zxingOverlayView.pauseAnimation()
    }

    /** 恢复解码与扫描线动画 */
    fun resumeScanning() {
        activeAnalyzer?.resume()
        binding.zxingOverlayView.resumeAnimation()
    }

    /** 主动释放相机、解码器及反馈资源 */
    fun release() {
        unbindCurrentSession()
        cameraController.close()
        feedbackManager.close()
    }

    private fun attachLifecycleObserver(lifecycleOwner: LifecycleOwner) {
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                binding.zxingOverlayView.resumeAnimation()
            }

            override fun onPause(owner: LifecycleOwner) {
                binding.zxingOverlayView.pauseAnimation()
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
    }
}
