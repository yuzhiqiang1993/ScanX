package com.yzq.scanx.compose

/**
 * 点击对焦触发点快照，用于驱动水波纹指示圈动效
 *
 * @property x 预览视图内的横坐标像素值
 * @property y 预览视图内的纵坐标像素值
 * @property triggerId 单调递增的触发序号，确保同位置重复点击也可重播动效
 */
data class FocusIndicatorState(
    val x: Float,
    val y: Float,
    val triggerId: Long,
)
