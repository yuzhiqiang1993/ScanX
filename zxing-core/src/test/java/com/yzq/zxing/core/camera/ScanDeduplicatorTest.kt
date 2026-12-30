package com.yzq.zxing.core.camera

import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeFormat
import com.yzq.zxing.core.model.ScanDeduplicationStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanDeduplicatorTest {

    @Test
    fun `Cooldown deduplicates each code independently without dropping different codes`() {
        val deduplicator = ScanDeduplicator(
            strategy = ScanDeduplicationStrategy.Cooldown(durationMs = 1000L),
            qrStableFrames = 1,
            oneDStableFrames = 1,
        )
        val codeA = BarcodeData("A", BarcodeFormat.QR_CODE)
        val codeB = BarcodeData("B", BarcodeFormat.QR_CODE)

        assertEquals(listOf(codeA), deduplicator.filterFrame(listOf(codeA), 1000L))
        assertTrue(deduplicator.isAlreadyScanned(codeA, 1500L))
        // 冷却期内同码 A 被抑制，但新码 B 立刻上报
        assertEquals(listOf(codeB), deduplicator.filterFrame(listOf(codeA, codeB), 1500L))
        // A 仍处于冷却，B 也进入冷却
        assertTrue(deduplicator.filterFrame(listOf(codeA, codeB), 1900L).isEmpty())
        // 2000ms 时 A 冷却结束，重新上报；B 仍在冷却
        assertEquals(listOf(codeA), deduplicator.filterFrame(listOf(codeA, codeB), 2000L))
    }

    @Test
    fun `DistinctInSession emits each code once until reset`() {
        val deduplicator = ScanDeduplicator(
            strategy = ScanDeduplicationStrategy.DistinctInSession,
            qrStableFrames = 1,
        )
        val codeA = BarcodeData("ITEM-001", BarcodeFormat.QR_CODE)

        assertEquals(1, deduplicator.filterFrame(listOf(codeA), 100L).size)
        assertTrue(deduplicator.filterFrame(listOf(codeA), 50000L).isEmpty())
        assertTrue(deduplicator.isAlreadyScanned(codeA, 50000L))

        deduplicator.reset()
        assertFalse(deduplicator.isAlreadyScanned(codeA, 50001L))
        assertEquals(1, deduplicator.filterFrame(listOf(codeA), 50001L).size)
    }

    @Test
    fun `UntilDisappeared waits for N consecutive missing frames before re-emitting`() {
        val deduplicator = ScanDeduplicator(
            strategy = ScanDeduplicationStrategy.UntilDisappeared(missingFramesToReset = 3),
            qrStableFrames = 1,
        )
        val code = BarcodeData("PKG-123", BarcodeFormat.QR_CODE)

        assertEquals(1, deduplicator.filterFrame(listOf(code), 100L).size)
        assertTrue(deduplicator.filterFrame(listOf(code), 200L).isEmpty())

        // 离开 2 帧又闪回，尚未达到重置阈值
        deduplicator.filterFrame(emptyList(), 300L)
        deduplicator.filterFrame(emptyList(), 400L)
        assertTrue(deduplicator.filterFrame(listOf(code), 500L).isEmpty())

        // 连续离开 3 帧后再次出现应重新触发
        deduplicator.filterFrame(emptyList(), 600L)
        deduplicator.filterFrame(emptyList(), 700L)
        deduplicator.filterFrame(emptyList(), 800L)
        assertFalse(deduplicator.isAlreadyScanned(code, 900L))
        assertEquals(1, deduplicator.filterFrame(listOf(code), 900L).size)
    }

    @Test
    fun `oneDStableFrames requires consecutive confirmation frames to prevent misreads`() {
        val deduplicator = ScanDeduplicator(
            strategy = ScanDeduplicationStrategy.None,
            qrStableFrames = 1,
            oneDStableFrames = 2,
        )
        val ean = BarcodeData("6901234567890", BarcodeFormat.EAN_13)

        // 第 1 帧暂不上报
        assertTrue(deduplicator.filterFrame(listOf(ean), 100L).isEmpty())
        // 连续第 2 帧一致，确认上报
        assertEquals(listOf(ean), deduplicator.filterFrame(listOf(ean), 200L))
    }
}
