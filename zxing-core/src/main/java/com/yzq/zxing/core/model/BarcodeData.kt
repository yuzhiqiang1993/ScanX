package com.yzq.zxing.core.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * 成功解码后的条码结构化数据
 *
 * @property content 解码文本内容
 * @property format 识别到的码制类型
 * @property rawBytes 原始字节数组，部分引擎或图片格式可能不可用
 * @property source 识别来源（相机实时流或相册图片）
 * @property cornerPoints 码在源图像中的特征角点列表
 */
@Parcelize
data class BarcodeData(
    val content: String,
    val format: BarcodeFormat,
    val rawBytes: ByteArray? = null,
    val source: ScanSource = ScanSource.CAMERA,
    val cornerPoints: List<BarcodePoint> = emptyList(),
) : Parcelable {

    override fun equals(other: Any?): Boolean {
        if (this === other) {
            return true
        }
        if (other !is BarcodeData) {
            return false
        }
        if (content != other.content) {
            return false
        }
        if (format != other.format) {
            return false
        }
        if (!rawBytes.contentEquals(other.rawBytes)) {
            return false
        }
        if (source != other.source) {
            return false
        }
        return cornerPoints == other.cornerPoints
    }

    override fun hashCode(): Int {
        var result = content.hashCode()
        result = 31 * result + format.hashCode()
        result = 31 * result + (rawBytes?.contentHashCode() ?: 0)
        result = 31 * result + source.hashCode()
        result = 31 * result + cornerPoints.hashCode()
        return result
    }
}
