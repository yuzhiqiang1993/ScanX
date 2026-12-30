package com.yzq.zxing.core.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * 条码在图像中的角点坐标
 *
 * @property x 横坐标像素值
 * @property y 纵坐标像素值
 */
@Parcelize
data class BarcodePoint(
    val x: Float,
    val y: Float,
) : Parcelable
