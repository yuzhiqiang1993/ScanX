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
 * @property cornerPoints 码在源图像中的原始特征角点像素坐标
 * @property boundingBox 码在已旋转 upright 图像坐标系中的归一化边界盒 `[0f, 1f]`
 * @property normalizedCornerPoints 码在已旋转 upright 图像坐标系中的归一化四角点（顺时针）
 */
@Parcelize
data class BarcodeData(
    val content: String,
    val format: BarcodeFormat,
    val rawBytes: ByteArray? = null,
    val source: ScanSource = ScanSource.CAMERA,
    val cornerPoints: List<BarcodePoint> = emptyList(),
    val boundingBox: NormalizedRect? = null,
    val normalizedCornerPoints: List<BarcodePoint> = emptyList(),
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
        if (cornerPoints != other.cornerPoints) {
            return false
        }
        if (boundingBox != other.boundingBox) {
            return false
        }
        return normalizedCornerPoints == other.normalizedCornerPoints
    }

    override fun hashCode(): Int {
        var result = content.hashCode()
        result = 31 * result + format.hashCode()
        result = 31 * result + (rawBytes?.contentHashCode() ?: 0)
        result = 31 * result + source.hashCode()
        result = 31 * result + cornerPoints.hashCode()
        result = 31 * result + (boundingBox?.hashCode() ?: 0)
        result = 31 * result + normalizedCornerPoints.hashCode()
        return result
    }
}
