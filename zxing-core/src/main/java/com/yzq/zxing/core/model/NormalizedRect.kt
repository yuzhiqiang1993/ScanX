package com.yzq.zxing.core.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * 归一化裁剪区域，四边取值范围为 [0f, 1f]，用于跨分辨率精确映射取景框
 *
 * @property left 左边界比例
 * @property top 上边界比例
 * @property right 右边界比例
 * @property bottom 下边界比例
 */
@Parcelize
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) : Parcelable {

    /**
     * 判断当前归一化矩形是否合法且面积大于零
     */
    fun isValid(): Boolean {
        val clampedLeft = left.coerceIn(0f, 1f)
        val clampedTop = top.coerceIn(0f, 1f)
        val clampedRight = right.coerceIn(0f, 1f)
        val clampedBottom = bottom.coerceIn(0f, 1f)
        return clampedRight > clampedLeft && clampedBottom > clampedTop
    }

    companion object {
        /** 完整画面区域 */
        @JvmField
        val FULL: NormalizedRect = NormalizedRect(0f, 0f, 1f, 1f)
    }
}
