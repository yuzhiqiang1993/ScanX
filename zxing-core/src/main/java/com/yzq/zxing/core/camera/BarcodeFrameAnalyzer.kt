package com.yzq.zxing.core.camera

import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.yzq.zxing.core.BuildConfig
import com.yzq.zxing.core.decoder.BarcodeDecoder
import com.yzq.zxing.core.decoder.FrameGeometry
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeDecodeRequest
import com.yzq.zxing.core.model.NormalizedRect
import com.yzq.zxing.core.model.ScanConfig
import com.yzq.zxing.core.model.ZxingException
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean

/**
 * CameraX 预览帧条码分析器
 *
 * 负责背压下安全串行解码、ROI 动态获取、连续扫码去重防抖与暗光亮度估算，
 * 并保证每一帧 [ImageProxy] 都在 finally 块中释放，杜绝相机流卡死。
 */
class BarcodeFrameAnalyzer(
    private val config: ScanConfig,
    private val decoder: BarcodeDecoder,
    private val roiProvider: () -> NormalizedRect?,
    private val onBarcodeDetected: (BarcodeData) -> Unit,
    private val onLowLightChanged: (Boolean) -> Unit = {},
) : ImageAnalysis.Analyzer {

    private val paused = AtomicBoolean(false)
    private val completedSingleScan = AtomicBoolean(false)

    private var frameIndex: Long = 0L
    private var lastContent: String? = null
    private var lastDetectedElapsedMs: Long = 0L
    private var lastLowLightState: Boolean = false
    private var consecutiveLowLightCount: Int = 0

    override fun analyze(imageProxy: ImageProxy) {
        try {
            if (paused.get() || completedSingleScan.get()) {
                return
            }
            evaluateLowLightIfNeeded(imageProxy)
            val request = buildDecodeRequest()
            val decodeResult = executeDecode(imageProxy, request)
            val data = decodeResult.getOrNull() ?: return
            dispatchIfEligible(data)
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

    private fun buildDecodeRequest(): BarcodeDecodeRequest {
        val roi = if (config.fullScreenScan) {
            null
        } else {
            roiProvider()
        }
        return BarcodeDecodeRequest(
            formats = config.formats,
            tryInverted = config.tryInverted,
            roi = roi,
        )
    }

    private fun executeDecode(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> {
        return runCatching {
            runBlocking {
                decoder.decode(imageProxy, request)
            }
        }.onFailure { error ->
            Log.e(TAG, "预览帧解码出现未预期异常", error)
        }.getOrElse { error ->
            Result.failure(error)
        }.onFailure { error ->
            if (LOG_ENABLE && error !is ZxingException.NotFound) {
                Log.w(TAG, "预览帧解码返回失败: ${error.message}")
            }
        }
    }

    private fun dispatchIfEligible(data: BarcodeData) {
        val now = SystemClock.elapsedRealtime()
        if (!config.continuousScan) {
            if (completedSingleScan.compareAndSet(false, true)) {
                onBarcodeDetected(data)
            }
            return
        }
        val isDuplicateWithinCooldown = data.content == lastContent &&
            (now - lastDetectedElapsedMs) < config.continuousScanCooldownMs
        if (isDuplicateWithinCooldown) {
            return
        }
        lastContent = data.content
        lastDetectedElapsedMs = now
        onBarcodeDetected(data)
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
                    onLowLightChanged(true)
                }
            } else {
                consecutiveLowLightCount = 0
            }
        } else {
            if (luma >= recoverThreshold) {
                lastLowLightState = false
                onLowLightChanged(false)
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
