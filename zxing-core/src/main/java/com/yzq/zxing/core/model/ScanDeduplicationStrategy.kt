package com.yzq.zxing.core.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * 连续扫码模式下的去重策略
 */
sealed class ScanDeduplicationStrategy : Parcelable {

    /**
     * 按条码内容独立冷却：同一内容在 [durationMs] 毫秒内不重复回调，不同内容立即回调
     */
    @Parcelize
    data class Cooldown(
        val durationMs: Long = DEFAULT_COOLDOWN_MS,
    ) : ScanDeduplicationStrategy()

    /**
     * 会话级唯一去重：当前会话内每个条码内容仅回调一次，适合盘点与批量核销
     */
    @Parcelize
    data object DistinctInSession : ScanDeduplicationStrategy()

    /**
     * 移出画面再入重置：条码持续停留在镜头内只触发一次，完全离开画面连续 [missingFramesToReset] 帧后才可重新触发
     */
    @Parcelize
    data class UntilDisappeared(
        val missingFramesToReset: Int = DEFAULT_MISSING_FRAMES,
    ) : ScanDeduplicationStrategy()

    /**
     * 不去重，每帧识别成功均回调
     */
    @Parcelize
    data object None : ScanDeduplicationStrategy()

    companion object {
        const val DEFAULT_COOLDOWN_MS: Long = 1500L
        const val DEFAULT_MISSING_FRAMES: Int = 6
    }
}
