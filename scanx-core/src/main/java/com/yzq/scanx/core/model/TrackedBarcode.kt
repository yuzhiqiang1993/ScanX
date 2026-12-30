package com.yzq.scanx.core.model

import android.graphics.RectF

/**
 * 已映射到预览视图/屏幕像素坐标系的实时追踪条码，供 View 与 Compose 覆盖层直接渲染贴附框与多码标点
 *
 * @property trackingId 稳定的追踪标识（同一帧及相邻帧平滑插值匹配键）
 * @property data 原始条码数据
 * @property boundingBox 屏幕/视图像素坐标下的外接矩形
 * @property quadPoints 屏幕/视图像素坐标下的多边形角点（通常为 4 个顺时针角点）
 * @property markerX 多码标点或确认圆点的建议屏幕横坐标（经防重叠调整后可能微偏于中心）
 * @property markerY 多码标点或确认圆点的建议屏幕纵坐标
 * @property isAlreadyScanned 在连续扫码去重策略下该码是否已触发过上报
 */
data class TrackedBarcode(
    val trackingId: String,
    val data: BarcodeData,
    val boundingBox: RectF,
    val quadPoints: List<BarcodePoint>,
    val markerX: Float = boundingBox.centerX(),
    val markerY: Float = boundingBox.centerY(),
    val isAlreadyScanned: Boolean = false,
)
