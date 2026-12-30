package com.yzq.scanx.core.camera

import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeFormat
import com.yzq.scanx.core.model.ScanDeduplicationStrategy

/**
 * 连续扫码去重与多帧稳定确认状态机（纯逻辑、无平台依赖，易于单测）
 *
 * 负责：
 * 1. 按码制执行连续帧稳定确认（如一维码默认连续 2 帧一致再确认，减少晃动误码）；
 * 2. 支持 4 种去重策略（独立多码冷却 / 会话唯一 / 移出画面再入重置 / 不去重）；
 * 3. 提供 [isAlreadyScanned] 查询，供 UI 贴附框区分“新码”与“已扫过”状态。
 */
class ScanDeduplicator(
    private val strategy: ScanDeduplicationStrategy,
    private val qrStableFrames: Int = 1,
    private val oneDStableFrames: Int = 2,
) {

    private val consecutiveHits = HashMap<String, Int>()
    private val lastReportedTimeMs = HashMap<String, Long>()
    private val sessionScannedKeys = HashSet<String>()
    private val missingFrameCounts = HashMap<String, Int>()

    /**
     * 输入当前帧识别到的全部条码，返回本帧通过稳定确认与去重过滤、应当上报给业务的条码列表
     *
     * @param detectedBarcodes 当前帧检测到的所有条码（允许为空，空帧用于推进 `UntilDisappeared` 计数）
     * @param nowElapsedMs 单调递增时钟毫秒值
     */
    @Synchronized
    fun filterFrame(
        detectedBarcodes: List<BarcodeData>,
        nowElapsedMs: Long,
    ): List<BarcodeData> {
        val presentKeys = HashSet<String>(detectedBarcodes.size)
        for (barcode in detectedBarcodes) {
            presentKeys.add(buildKey(barcode))
        }
        updateStabilityCounters(presentKeys)
        advanceDisappearanceCounters(presentKeys)

        if (detectedBarcodes.isEmpty()) {
            return emptyList()
        }

        val emittedThisFrame = HashSet<String>()
        val result = ArrayList<BarcodeData>(detectedBarcodes.size)
        for (barcode in detectedBarcodes) {
            val key = buildKey(barcode)
            if (!emittedThisFrame.add(key)) {
                continue
            }
            val requiredFrames = requiredStableFramesFor(barcode.format)
            val hits = consecutiveHits[key] ?: 0
            if (hits < requiredFrames) {
                continue
            }
            if (shouldEmit(key, nowElapsedMs)) {
                recordEmission(key, nowElapsedMs)
                result.add(barcode)
            }
        }
        return result
    }

    /**
     * 查询某条码在当前策略下是否处于“已扫描并处于抑制状态”，便于 UI 渲染柔和的已读态贴附框
     */
    @Synchronized
    fun isAlreadyScanned(barcode: BarcodeData, nowElapsedMs: Long): Boolean {
        val key = buildKey(barcode)
        return when (strategy) {
            is ScanDeduplicationStrategy.Cooldown -> {
                val last = lastReportedTimeMs[key] ?: return false
                (nowElapsedMs - last) < strategy.durationMs
            }

            ScanDeduplicationStrategy.DistinctInSession -> {
                sessionScannedKeys.contains(key)
            }

            is ScanDeduplicationStrategy.UntilDisappeared -> {
                missingFrameCounts.containsKey(key)
            }

            ScanDeduplicationStrategy.None -> false
        }
    }

    /** 清空全部去重与稳定帧历史（常用于盘点模式“重新开始”或恢复扫描） */
    @Synchronized
    fun reset() {
        consecutiveHits.clear()
        lastReportedTimeMs.clear()
        sessionScannedKeys.clear()
        missingFrameCounts.clear()
    }

    private fun updateStabilityCounters(presentKeys: Set<String>) {
        val iterator = consecutiveHits.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (!presentKeys.contains(entry.key)) {
                iterator.remove()
            }
        }
        for (key in presentKeys) {
            val nextCount = (consecutiveHits[key] ?: 0) + 1
            consecutiveHits[key] = nextCount
        }
    }

    private fun advanceDisappearanceCounters(presentKeys: Set<String>) {
        val untilDisappeared = strategy as? ScanDeduplicationStrategy.UntilDisappeared ?: return
        val threshold = untilDisappeared.missingFramesToReset.coerceAtLeast(1)
        val iterator = missingFrameCounts.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (presentKeys.contains(entry.key)) {
                entry.setValue(0)
            } else {
                val missed = entry.value + 1
                if (missed >= threshold) {
                    iterator.remove()
                } else {
                    entry.setValue(missed)
                }
            }
        }
    }

    private fun shouldEmit(key: String, nowElapsedMs: Long): Boolean {
        return when (strategy) {
            is ScanDeduplicationStrategy.Cooldown -> {
                val last = lastReportedTimeMs[key]
                last == null || (nowElapsedMs - last) >= strategy.durationMs
            }

            ScanDeduplicationStrategy.DistinctInSession -> {
                !sessionScannedKeys.contains(key)
            }

            is ScanDeduplicationStrategy.UntilDisappeared -> {
                !missingFrameCounts.containsKey(key)
            }

            ScanDeduplicationStrategy.None -> true
        }
    }

    private fun recordEmission(key: String, nowElapsedMs: Long) {
        when (strategy) {
            is ScanDeduplicationStrategy.Cooldown -> {
                lastReportedTimeMs[key] = nowElapsedMs
            }

            ScanDeduplicationStrategy.DistinctInSession -> {
                sessionScannedKeys.add(key)
            }

            is ScanDeduplicationStrategy.UntilDisappeared -> {
                missingFrameCounts[key] = 0
            }

            ScanDeduplicationStrategy.None -> Unit
        }
    }

    private fun requiredStableFramesFor(format: BarcodeFormat): Int {
        return if (format in BarcodeFormat.ONE_D) {
            oneDStableFrames.coerceAtLeast(1)
        } else {
            qrStableFrames.coerceAtLeast(1)
        }
    }

    private fun buildKey(barcode: BarcodeData): String {
        return "${barcode.format.name}:${barcode.content}"
    }
}
