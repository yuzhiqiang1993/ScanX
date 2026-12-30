package com.yzq.scanx.core.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * 扫码功能核心配置项，支持 Parcelable 跨页面传递及 Java/Kotlin Builder 构建
 *
 * @property formats 允许识别的码制集合，默认支持全部常见一维码和二维码
 * @property fullScreenScan 是否全屏识别；设为 false 时仅识别取景框内部区域
 * @property continuousScan 是否连续扫码；为 false 时识别到首个确认结果即停止
 * @property continuousScanCooldownMs 连续扫码冷却时长（保留向后兼容，优先使用 [deduplicationStrategy]）
 * @property deduplicationStrategy 连续扫码去重策略（冷却 / 会话唯一 / 移出重置 / 不去重）
 * @property interactionMode 单码命中交互模式（自动落点返回 / iOS 贴附点击确认）
 * @property singleCodeConfirmDelayMs 自动返回模式下命中落点定格微动效时长（毫秒），设为 0 即刻返回
 * @property multiCodeSelectionEnabled 同帧识别到多个不同条码时是否冻结画面并展示标点供用户选择
 * @property maxBarcodesPerFrame 单帧最多识别的条码数量
 * @property autoZoomEnabled 是否启用远距离小码自动变焦放大
 * @property maxAutoZoomRatio 自动变焦允许达到的最大倍率上限
 * @property doubleTapZoomEnabled 是否支持双击预览在 1x / 2x 之间快速切换
 * @property stableFrameCount 二维码连续一致确认帧数（默认 1 帧即确认）
 * @property oneDStableFrameCount 一维码连续一致确认帧数（默认 2 帧防抖误读）
 * @property resolutionMode 相机分析帧分辨率档位（均衡 720p / 高清 1080p）
 * @property lensFacing 相机镜头方向（默认后置 [CameraLensFacing.BACK]，可选前置 [CameraLensFacing.FRONT]）
 * @property showAlbum 是否在默认扫码页展示相册识图按钮
 * @property showFlashlight 是否展示手电筒按钮（仍以设备具备闪光灯硬件为前提）
 * @property autoPromptFlashlightInLowLight 暗光环境下是否主动提示开启手电筒
 * @property lowLightLumaThreshold 触发暗光提示的平均亮度阈值，范围 [0, 255]
 * @property playBeep 识别成功后是否播放提示音（遵循系统静音/震动模式）
 * @property vibrate 识别成功后是否触发触觉反馈
 * @property tryInverted 是否尝试识别暗底白码等反色条码
 * @property inactivityTimeoutMs 无操作自动关闭超时（毫秒），设为 <= 0 表示关闭
 * @property overlayStyle 扫描框与贴附追踪样式配置
 * @property decoderFactoryClassName 指定解码器工厂类全限定名，为 null 时按优先级自动选择已接入引擎
 */
@Parcelize
data class ScanConfig(
    val formats: Set<BarcodeFormat> = BarcodeFormat.ALL,
    val fullScreenScan: Boolean = true,
    val continuousScan: Boolean = false,
    val continuousScanCooldownMs: Long = DEFAULT_COOLDOWN_MS,
    val deduplicationStrategy: ScanDeduplicationStrategy =
        ScanDeduplicationStrategy.Cooldown(continuousScanCooldownMs),
    val interactionMode: ScanInteractionMode = ScanInteractionMode.AUTO_RETURN,
    val singleCodeConfirmDelayMs: Long = DEFAULT_CONFIRM_DELAY_MS,
    val multiCodeSelectionEnabled: Boolean = true,
    val maxBarcodesPerFrame: Int = BarcodeDecodeRequest.DEFAULT_MAX_BARCODES,
    val autoZoomEnabled: Boolean = true,
    val maxAutoZoomRatio: Float = DEFAULT_MAX_AUTO_ZOOM_RATIO,
    val doubleTapZoomEnabled: Boolean = true,
    val stableFrameCount: Int = 1,
    val oneDStableFrameCount: Int = DEFAULT_ONE_D_STABLE_FRAMES,
    val resolutionMode: AnalysisResolutionMode = AnalysisResolutionMode.BALANCED,
    val lensFacing: CameraLensFacing = CameraLensFacing.BACK,
    val showAlbum: Boolean = true,
    val showFlashlight: Boolean = true,
    val autoPromptFlashlightInLowLight: Boolean = true,
    val lowLightLumaThreshold: Int = DEFAULT_LOW_LIGHT_THRESHOLD,
    val playBeep: Boolean = true,
    val vibrate: Boolean = true,
    val tryInverted: Boolean = true,
    val inactivityTimeoutMs: Long = DEFAULT_INACTIVITY_TIMEOUT_MS,
    val overlayStyle: ScanOverlayStyle = ScanOverlayStyle(),
    val decoderFactoryClassName: String? = null,
) : Parcelable {

    /**
     * 供 Java 与 Kotlin 链式调用的配置构建器
     */
    class Builder {
        private var formats: Set<BarcodeFormat> = BarcodeFormat.ALL
        private var fullScreenScan: Boolean = true
        private var continuousScan: Boolean = false
        private var continuousScanCooldownMs: Long = DEFAULT_COOLDOWN_MS
        private var deduplicationStrategy: ScanDeduplicationStrategy =
            ScanDeduplicationStrategy.Cooldown(DEFAULT_COOLDOWN_MS)
        private var interactionMode: ScanInteractionMode = ScanInteractionMode.AUTO_RETURN
        private var singleCodeConfirmDelayMs: Long = DEFAULT_CONFIRM_DELAY_MS
        private var multiCodeSelectionEnabled: Boolean = true
        private var maxBarcodesPerFrame: Int = BarcodeDecodeRequest.DEFAULT_MAX_BARCODES
        private var autoZoomEnabled: Boolean = true
        private var maxAutoZoomRatio: Float = DEFAULT_MAX_AUTO_ZOOM_RATIO
        private var doubleTapZoomEnabled: Boolean = true
        private var stableFrameCount: Int = 1
        private var oneDStableFrameCount: Int = DEFAULT_ONE_D_STABLE_FRAMES
        private var resolutionMode: AnalysisResolutionMode = AnalysisResolutionMode.BALANCED
        private var lensFacing: CameraLensFacing = CameraLensFacing.BACK
        private var showAlbum: Boolean = true
        private var showFlashlight: Boolean = true
        private var autoPromptFlashlightInLowLight: Boolean = true
        private var lowLightLumaThreshold: Int = DEFAULT_LOW_LIGHT_THRESHOLD
        private var playBeep: Boolean = true
        private var vibrate: Boolean = true
        private var tryInverted: Boolean = true
        private var inactivityTimeoutMs: Long = DEFAULT_INACTIVITY_TIMEOUT_MS
        private var overlayStyle: ScanOverlayStyle = ScanOverlayStyle()
        private var decoderFactoryClassName: String? = null

        fun formats(formats: Set<BarcodeFormat>): Builder = apply {
            if (formats.isNotEmpty()) {
                this.formats = formats.toSet()
            }
        }

        fun fullScreenScan(enabled: Boolean): Builder = apply {
            fullScreenScan = enabled
        }

        fun continuousScan(enabled: Boolean): Builder = apply {
            continuousScan = enabled
        }

        fun continuousScanCooldownMs(cooldownMs: Long): Builder = apply {
            val sanitized = cooldownMs.coerceAtLeast(0L)
            continuousScanCooldownMs = sanitized
            deduplicationStrategy = ScanDeduplicationStrategy.Cooldown(sanitized)
        }

        fun deduplicationStrategy(strategy: ScanDeduplicationStrategy): Builder = apply {
            deduplicationStrategy = strategy
            if (strategy is ScanDeduplicationStrategy.Cooldown) {
                continuousScanCooldownMs = strategy.durationMs.coerceAtLeast(0L)
            }
        }

        fun interactionMode(mode: ScanInteractionMode): Builder = apply {
            interactionMode = mode
        }

        fun singleCodeConfirmDelayMs(delayMs: Long): Builder = apply {
            singleCodeConfirmDelayMs = delayMs.coerceIn(0L, MAX_CONFIRM_DELAY_MS)
        }

        fun multiCodeSelectionEnabled(enabled: Boolean): Builder = apply {
            multiCodeSelectionEnabled = enabled
        }

        fun maxBarcodesPerFrame(maxCount: Int): Builder = apply {
            maxBarcodesPerFrame = maxCount.coerceIn(1, MAX_BARCODES_LIMIT)
        }

        fun autoZoomEnabled(enabled: Boolean): Builder = apply {
            autoZoomEnabled = enabled
        }

        fun maxAutoZoomRatio(maxRatio: Float): Builder = apply {
            maxAutoZoomRatio = maxRatio.coerceIn(1.0f, MAX_ALLOWED_ZOOM_RATIO)
        }

        fun doubleTapZoomEnabled(enabled: Boolean): Builder = apply {
            doubleTapZoomEnabled = enabled
        }

        fun stableFrameCount(count: Int): Builder = apply {
            stableFrameCount = count.coerceIn(1, MAX_STABLE_FRAMES)
        }

        fun oneDStableFrameCount(count: Int): Builder = apply {
            oneDStableFrameCount = count.coerceIn(1, MAX_STABLE_FRAMES)
        }

        fun resolutionMode(mode: AnalysisResolutionMode): Builder = apply {
            resolutionMode = mode
        }

        fun lensFacing(facing: CameraLensFacing): Builder = apply {
            lensFacing = facing
        }

        fun showAlbum(show: Boolean): Builder = apply {
            showAlbum = show
        }

        fun showFlashlight(show: Boolean): Builder = apply {
            showFlashlight = show
        }

        fun autoPromptFlashlightInLowLight(enabled: Boolean): Builder = apply {
            autoPromptFlashlightInLowLight = enabled
        }

        fun lowLightLumaThreshold(threshold: Int): Builder = apply {
            lowLightLumaThreshold = threshold.coerceIn(0, MAX_LUMA)
        }

        fun playBeep(enabled: Boolean): Builder = apply {
            playBeep = enabled
        }

        fun vibrate(enabled: Boolean): Builder = apply {
            vibrate = enabled
        }

        fun tryInverted(enabled: Boolean): Builder = apply {
            tryInverted = enabled
        }

        fun inactivityTimeoutMs(timeoutMs: Long): Builder = apply {
            inactivityTimeoutMs = timeoutMs
        }

        fun overlayStyle(style: ScanOverlayStyle): Builder = apply {
            overlayStyle = style
        }

        fun decoderFactoryClassName(className: String?): Builder = apply {
            decoderFactoryClassName = className
        }

        fun build(): ScanConfig = ScanConfig(
            formats = formats,
            fullScreenScan = fullScreenScan,
            continuousScan = continuousScan,
            continuousScanCooldownMs = continuousScanCooldownMs,
            deduplicationStrategy = deduplicationStrategy,
            interactionMode = interactionMode,
            singleCodeConfirmDelayMs = singleCodeConfirmDelayMs,
            multiCodeSelectionEnabled = multiCodeSelectionEnabled,
            maxBarcodesPerFrame = maxBarcodesPerFrame,
            autoZoomEnabled = autoZoomEnabled,
            maxAutoZoomRatio = maxAutoZoomRatio,
            doubleTapZoomEnabled = doubleTapZoomEnabled,
            stableFrameCount = stableFrameCount,
            oneDStableFrameCount = oneDStableFrameCount,
            resolutionMode = resolutionMode,
            lensFacing = lensFacing,
            showAlbum = showAlbum,
            showFlashlight = showFlashlight,
            autoPromptFlashlightInLowLight = autoPromptFlashlightInLowLight,
            lowLightLumaThreshold = lowLightLumaThreshold,
            playBeep = playBeep,
            vibrate = vibrate,
            tryInverted = tryInverted,
            inactivityTimeoutMs = inactivityTimeoutMs,
            overlayStyle = overlayStyle,
            decoderFactoryClassName = decoderFactoryClassName,
        )
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS: Long = 1500L
        const val DEFAULT_CONFIRM_DELAY_MS: Long = 160L
        const val DEFAULT_MAX_AUTO_ZOOM_RATIO: Float = 4.0f
        const val DEFAULT_ONE_D_STABLE_FRAMES: Int = 2
        const val DEFAULT_LOW_LIGHT_THRESHOLD: Int = 55
        const val DEFAULT_INACTIVITY_TIMEOUT_MS: Long = 5 * 60 * 1000L
        private const val MAX_CONFIRM_DELAY_MS: Long = 1500L
        private const val MAX_BARCODES_LIMIT: Int = 10
        private const val MAX_ALLOWED_ZOOM_RATIO: Float = 10.0f
        private const val MAX_STABLE_FRAMES: Int = 5
        private const val MAX_LUMA: Int = 255

        /**
         * Kotlin DSL 便捷构造方法
         */
        @JvmStatic
        fun create(block: Builder.() -> Unit): ScanConfig {
            return Builder().apply(block).build()
        }
    }
}
