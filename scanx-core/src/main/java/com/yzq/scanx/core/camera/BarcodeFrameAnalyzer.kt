package com.yzq.scanx.core.camera

import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.yzq.scanx.core.BuildConfig
import com.yzq.scanx.core.decoder.BarcodeDecoder
import com.yzq.scanx.core.decoder.FrameGeometry
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeDecodeRequest
import com.yzq.scanx.core.model.BarcodeFrameResult
import com.yzq.scanx.core.model.ScanConfig
import com.yzq.scanx.core.model.ScanInteractionMode
import com.yzq.scanx.core.model.ScanXException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking

/**
 * CameraX 预览帧条码分析器
 *
 * 统一调度：
 * - 单帧多码解码与精准 ROI 裁剪；
 * - 实时贴附追踪帧推送（含空帧清理，驱动 iOS 风格动态框）；
 * - 同帧多码冻结标点选择分发；
 * - 连续扫码 4 策略去重与一维码稳定帧防误读；
 * - 引擎无关的远距离小码自动变焦触发与暗光亮度检测。
 */
class BarcodeFrameAnalyzer(
    private val config: ScanConfig,
    private val decoder: BarcodeDecoder,
    private val callbacks: BarcodeAnalyzerCallbacks,
    private val autoZoomController: AutoZoomController = AutoZoomController(
        enabled = config.autoZoomEnabled,
        maxAutoZoomRatio = config.maxAutoZoomRatio,
    ),
) : ImageAnalysis.Analyzer {

    private val paused = AtomicBoolean(false)
    private val completedSingleScan = AtomicBoolean(false)
    private val deduplicator = ScanDeduplicator(
        strategy = config.deduplicationStrategy,
        qrStableFrames = config.stableFrameCount,
        oneDStableFrames = config.oneDStableFrameCount,
    )

    private var frameIndex: Long = 0L
    private var lastLowLightState: Boolean = false
    private var consecutiveLowLightCount: Int = 0

    override fun analyze(imageProxy: ImageProxy) {
        try {
            if (paused.get() || completedSingleScan.get()) {
                return
            }
            evaluateLowLightIfNeeded(imageProxy)
            val request = buildDecodeRequest()
            val nowMs = SystemClock.elapsedRealtime()
            val frameResult = executeDecode(imageProxy, request)
            handleFrameResult(frameResult, nowMs)
        } finally {
            imageProxy.close()
        }
    }

    /** 暂停帧解码（保留预览画面） */
    fun pause() {
        paused.set(true)
    }

    /** 恢复帧解码，并重置单次扫码完成标记 */
    fun resume() {
        completedSingleScan.set(false)
        paused.set(false)
    }

    /** 重置连续扫码去重历史（适合盘点重来或重新开始） */
    fun resetDeduplication() {
        deduplicator.reset()
    }

    /** 用户手动缩放时通知自动变焦控制器暂时让权 */
    fun notifyManualZoom() {
        autoZoomController.onManualZoomInteraction(SystemClock.elapsedRealtime())
    }

    private fun buildDecodeRequest(): BarcodeDecodeRequest {
        val roi = if (config.fullScreenScan) {
            null
        } else {
            callbacks.roiProvider()
        }
        val maxCodes = if (config.multiCodeSelectionEnabled || config.continuousScan) {
            config.maxBarcodesPerFrame.coerceAtLeast(1)
        } else {
            1
        }
        return BarcodeDecodeRequest(
            formats = config.formats,
            tryInverted = config.tryInverted,
            roi = roi,
            maxBarcodes = maxCodes,
            enableOneDMultiOrientation = true,
        )
    }

    private fun executeDecode(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): BarcodeFrameResult {
        val rotation = FrameGeometry.normalizeRotation(imageProxy.imageInfo.rotationDegrees)
        val uprightWidth = if (rotation == 90 || rotation == 270) {
            imageProxy.height
        } else {
            imageProxy.width
        }
        val uprightHeight = if (rotation == 90 || rotation == 270) {
            imageProxy.width
        } else {
            imageProxy.height
        }

        val decodeResult = runCatching {
            runBlocking {
                decoder.decodeAll(imageProxy, request)
            }
        }.onFailure { error ->
            Log.e(TAG, "预览帧解码出现未预期异常", error)
        }.getOrElse { error ->
            Result.failure(error)
        }

        if (decodeResult.isFailure) {
            val error = decodeResult.exceptionOrNull()
            if (LOG_ENABLE && error != null && error !is ScanXException.NotFound) {
                Log.w(TAG, "预览帧解码返回失败: ${error.message}")
            }
            return BarcodeFrameResult(emptyList(), uprightWidth, uprightHeight)
        }
        return decodeResult.getOrDefault(BarcodeFrameResult(emptyList(), uprightWidth, uprightHeight))
    }

    private fun handleFrameResult(
        frameResult: BarcodeFrameResult,
        nowMs: Long,
    ) {
        val distinctBarcodes = frameResult.barcodes.distinctBy { item -> "${item.format.name}:${item.content}" }
        val normalizedFrame = frameResult.copy(barcodes = distinctBarcodes)

        // 先向 UI 推送实时追踪快照（空帧也会推，用于清除已移出画面的贴附框）
        callbacks.onFrameTracked(normalizedFrame) { barcode ->
            config.continuousScan && deduplicator.isAlreadyScanned(barcode, nowMs)
        }

        if (distinctBarcodes.isEmpty()) {
            deduplicator.filterFrame(emptyList(), nowMs)
            return
        }

        evaluateAutoZoom(distinctBarcodes, nowMs)

        // iOS 贴附点击确认模式下只实时渲染贴附框和悬浮胶囊，不自动结束扫描
        if (config.interactionMode == ScanInteractionMode.TAP_TO_CONFIRM) {
            return
        }

        // 单次扫码模式且同帧发现 >= 2 个不同码时，冻结画面交由用户点选
        if (!config.continuousScan && config.multiCodeSelectionEnabled && distinctBarcodes.size >= 2) {
            if (completedSingleScan.compareAndSet(false, true)) {
                paused.set(true)
                callbacks.onMultiBarcodesDetected(normalizedFrame)
            }
            return
        }

        val eligible = deduplicator.filterFrame(distinctBarcodes, nowMs)
        if (eligible.isEmpty()) {
            return
        }

        if (!config.continuousScan) {
            if (completedSingleScan.compareAndSet(false, true)) {
                callbacks.onBarcodeDetected(eligible.first())
            }
            return
        }

        for (barcode in eligible) {
            callbacks.onBarcodeDetected(barcode)
        }
    }

    private fun evaluateAutoZoom(
        barcodes: List<BarcodeData>,
        nowMs: Long,
    ) {
        if (!config.autoZoomEnabled) {
            return
        }
        val (currentZoom, minZoom, maxZoom) = callbacks.currentZoomProvider()
        val nextZoom = autoZoomController.evaluateDetectedBarcodes(
            barcodes = barcodes,
            currentRatio = currentZoom,
            minZoomRatio = minZoom,
            maxZoomRatio = maxZoom,
            nowElapsedMs = nowMs,
        )
        if (nextZoom != null) {
            callbacks.onAutoZoomRequested(nextZoom)
        }
    }

    private fun evaluateLowLightIfNeeded(imageProxy: ImageProxy) {
        if (!config.autoPromptFlashlightInLowLight) {
            return
        }
        frameIndex++
        if (frameIndex % LUMA_CHECK_FRAME_INTERVAL != 0L) {
            return
        }
        val luma = FrameGeometry.estimateAverageLuma(imageProxy)
        val lowThreshold = config.lowLightLumaThreshold
        val recoverThreshold = (lowThreshold + LUMA_HYSTERESIS_DELTA).coerceAtMost(MAX_LUMA)

        if (!lastLowLightState) {
            if (luma <= lowThreshold) {
                consecutiveLowLightCount++
                if (consecutiveLowLightCount >= LOW_LIGHT_TRIGGER_COUNT) {
                    lastLowLightState = true
                    consecutiveLowLightCount = 0
                    callbacks.onLowLightChanged(true)
                }
            } else {
                consecutiveLowLightCount = 0
            }
        } else {
            if (luma >= recoverThreshold) {
                lastLowLightState = false
                callbacks.onLowLightChanged(false)
            }
        }
    }

    companion object {
        private const val TAG = "BarcodeFrameAnalyzer"
        private val LOG_ENABLE = BuildConfig.DEBUG

        private const val LUMA_CHECK_FRAME_INTERVAL = 8L
        private const val LOW_LIGHT_TRIGGER_COUNT = 2
        private const val LUMA_HYSTERESIS_DELTA = 18
        private const val MAX_LUMA = 255
    }
}
