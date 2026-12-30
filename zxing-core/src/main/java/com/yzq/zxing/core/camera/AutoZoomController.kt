package com.yzq.zxing.core.camera

import com.yzq.zxing.core.model.BarcodeData

/**
 * 远距离小码自动变焦决策控制器（引擎无关、纯逻辑、防拉风箱、尊重用户手势优先权）
 *
 * 协同两条信号源：
 * 1. 引擎原生预变焦建议（例如 ML Kit 17.3 `ZoomSuggestionOptions` 在未解码前识别到远处小轮廓）；
 * 2. 通用条码面积占比估算（对 ZXing-C++ / ZXing-Java / ML Kit 全部生效：码占比过小时自动平滑拉近）。
 */
class AutoZoomController(
    private val enabled: Boolean = true,
    private val maxAutoZoomRatio: Float = DEFAULT_MAX_ZOOM_RATIO,
    private val triggerMaxExtentRatio: Float = DEFAULT_TRIGGER_EXTENT,
    private val targetExtentRatio: Float = DEFAULT_TARGET_EXTENT,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    private val manualOverrideWindowMs: Long = DEFAULT_MANUAL_OVERRIDE_MS,
) {

    private var lastAutoZoomElapsedMs: Long = 0L
    private var manualOverrideUntilElapsedMs: Long = 0L

    /**
     * 当用户执行双指缩放或双击变焦时调用，在让权窗口内暂停自动变焦，避免与用户抢夺控制权
     */
    @Synchronized
    fun onManualZoomInteraction(nowElapsedMs: Long) {
        manualOverrideUntilElapsedMs = nowElapsedMs + manualOverrideWindowMs
    }

    /**
     * 评估引擎原生的变焦倍率建议（如 ML Kit ZoomSuggestion）
     *
     * @return 如需调整变焦，返回钳位并限步后的目标倍率；无需调整返回 null
     */
    @Synchronized
    fun evaluateEngineSuggestion(
        suggestedRatio: Float,
        currentRatio: Float,
        minZoomRatio: Float,
        maxZoomRatio: Float,
        nowElapsedMs: Long,
    ): Float? {
        if (!canAdjustZoom(nowElapsedMs)) {
            return null
        }
        val effectiveMax = minOf(maxZoomRatio, maxAutoZoomRatio).coerceAtLeast(minZoomRatio)
        val desired = suggestedRatio.coerceIn(minZoomRatio, effectiveMax)
        if (desired - currentRatio < MIN_ZOOM_DELTA) {
            return null
        }
        val stepped = minOf(desired, currentRatio * MAX_STEP_MULTIPLIER)
            .coerceIn(minZoomRatio, effectiveMax)
        lastAutoZoomElapsedMs = nowElapsedMs
        return stepped
    }

    /**
     * 根据当前帧检测到的条码边界框占比，评估是否应自动放大拉近
     *
     * @return 如检测到远距离小码，返回平滑目标倍率；否则返回 null
     */
    @Synchronized
    fun evaluateDetectedBarcodes(
        barcodes: List<BarcodeData>,
        currentRatio: Float,
        minZoomRatio: Float,
        maxZoomRatio: Float,
        nowElapsedMs: Long,
    ): Float? {
        if (!canAdjustZoom(nowElapsedMs) || barcodes.isEmpty()) {
            return null
        }
        var maxExtent = 0f
        for (barcode in barcodes) {
            val box = barcode.boundingBox ?: continue
            if (!box.isValid()) {
                continue
            }
            val extent = maxOf(box.right - box.left, box.bottom - box.top)
            if (extent > maxExtent) {
                maxExtent = extent
            }
        }
        if (maxExtent <= 0f || maxExtent >= triggerMaxExtentRatio) {
            return null
        }
        val desiredFactor = (targetExtentRatio / maxExtent).coerceIn(1.2f, MAX_STEP_MULTIPLIER)
        val effectiveMax = minOf(maxZoomRatio, maxAutoZoomRatio).coerceAtLeast(minZoomRatio)
        val targetRatio = (currentRatio * desiredFactor).coerceIn(minZoomRatio, effectiveMax)
        if (targetRatio - currentRatio < MIN_ZOOM_DELTA) {
            return null
        }
        lastAutoZoomElapsedMs = nowElapsedMs
        return targetRatio
    }

    /** 重置防抖与让权计时 */
    @Synchronized
    fun reset() {
        lastAutoZoomElapsedMs = 0L
        manualOverrideUntilElapsedMs = 0L
    }

    private fun canAdjustZoom(nowElapsedMs: Long): Boolean {
        if (!enabled) {
            return false
        }
        if (nowElapsedMs < manualOverrideUntilElapsedMs) {
            return false
        }
        return (nowElapsedMs - lastAutoZoomElapsedMs) >= cooldownMs
    }

    companion object {
        const val DEFAULT_MAX_ZOOM_RATIO: Float = 4.0f
        const val DEFAULT_TRIGGER_EXTENT: Float = 0.18f
        const val DEFAULT_TARGET_EXTENT: Float = 0.34f
        const val DEFAULT_COOLDOWN_MS: Long = 500L
        const val DEFAULT_MANUAL_OVERRIDE_MS: Long = 4000L
        private const val MAX_STEP_MULTIPLIER: Float = 1.65f
        private const val MIN_ZOOM_DELTA: Float = 0.12f
    }
}
