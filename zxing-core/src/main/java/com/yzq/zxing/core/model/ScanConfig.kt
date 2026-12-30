package com.yzq.zxing.core.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * 扫码功能核心配置项，支持 Parcelable 跨页面传递及 Java Builder 构建
 *
 * @property formats 允许识别的码制集合，默认支持全部常见一维码和二维码
 * @property fullScreenScan 是否全屏识别；设为 false 时仅识别取景框内部区域
 * @property continuousScan 是否连续扫码；为 false 时识别到首个结果即停止
 * @property continuousScanCooldownMs 连续扫码模式下同一结果的防抖冷却时长（毫秒）
 * @property showAlbum 是否在默认扫码页展示相册识图按钮
 * @property showFlashlight 是否展示手电筒按钮（仍以设备具备闪光灯硬件为前提）
 * @property autoPromptFlashlightInLowLight 暗光环境下是否主动提示开启手电筒
 * @property lowLightLumaThreshold 触发暗光提示的平均亮度阈值，范围 [0, 255]
 * @property playBeep 识别成功后是否播放提示音（遵循系统静音/震动模式）
 * @property vibrate 识别成功后是否触发触觉反馈
 * @property tryInverted 是否尝试识别暗底白码等反色条码
 * @property inactivityTimeoutMs 无操作自动关闭超时（毫秒），设为 <= 0 表示关闭
 * @property overlayStyle 扫描框样式配置
 * @property decoderFactoryClassName 指定解码器工厂类全限定名，为 null 时按优先级自动选择已接入引擎
 */
@Parcelize
data class ScanConfig(
    val formats: Set<BarcodeFormat> = BarcodeFormat.ALL,
    val fullScreenScan: Boolean = true,
    val continuousScan: Boolean = false,
    val continuousScanCooldownMs: Long = DEFAULT_COOLDOWN_MS,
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
            continuousScanCooldownMs = cooldownMs.coerceAtLeast(0L)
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
        const val DEFAULT_LOW_LIGHT_THRESHOLD: Int = 55
        const val DEFAULT_INACTIVITY_TIMEOUT_MS: Long = 5 * 60 * 1000L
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
