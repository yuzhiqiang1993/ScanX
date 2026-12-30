package com.yzq.zxing.core.decoder

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeDecodeRequest
import com.yzq.zxing.core.model.BarcodeFrameResult
import com.yzq.zxing.core.model.ZxingException
import java.io.Closeable

/**
 * 可插拔条码解码引擎统一接口
 *
 * 所有内置引擎（ZXing-Java、ZXing-C++、ML Kit）及第三方自定义引擎均实现此接口。
 * 支持单帧多码识别（[decodeAll]）与单码便捷解码（[decode]），以及可选的远距离自动变焦建议回调。
 * 调用方在单次解码期间不需要关闭 [ImageProxy]，由外层分析器统一释放。
 */
interface BarcodeDecoder : Closeable {

    /** 引擎唯一标识名称，如 "zxing-java"、"zxing-cpp"、"mlkit" */
    val name: String

    /**
     * 解码单帧相机实时图像并返回首个条码
     */
    suspend fun decode(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData>

    /**
     * 解码静态位图并返回首个条码（常用于相册识图）
     */
    suspend fun decodeBitmap(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData>

    /**
     * 解码单帧相机实时图像中的全部条码（带 upright 帧尺寸与归一化坐标，用于多码选择与实时贴附）
     */
    suspend fun decodeAll(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeFrameResult> {
        val rotation = FrameGeometry.normalizeRotation(imageProxy.imageInfo.rotationDegrees)
        val uprightWidth = if (rotation == 90 || rotation == 270) {
            imageProxy.height
        } else {
            imageProxy.width
        }
        val uprightHeight = if (rotation == 90 || rotation == 270) {
            imageProxy.width
        } else {
            imageProxy.height
        }
        return decode(imageProxy, request).map { single ->
            BarcodeFrameResult(
                barcodes = listOf(single),
                frameWidth = uprightWidth,
                frameHeight = uprightHeight,
            )
        }
    }

    /**
     * 解码静态位图中的全部条码
     */
    suspend fun decodeBitmapAll(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeFrameResult> {
        if (bitmap.width <= 0 || bitmap.height <= 0) {
            return Result.failure(ZxingException.InvalidArgument("位图尺寸无效"))
        }
        return decodeBitmap(bitmap, request).map { single ->
            BarcodeFrameResult(
                barcodes = listOf(single),
                frameWidth = bitmap.width,
                frameHeight = bitmap.height,
            )
        }
    }

    /**
     * 注册引擎原生自动变焦建议回调（如 ML Kit 17.3 的 ZoomSuggestionOptions）
     *
     * @param maxSupportedZoomRatio 当前相机硬件支持的最大变焦倍率
     * @param listener 引擎建议拉近到的目标变焦倍率回调，传入 null 解除监听
     */
    fun setZoomSuggestionListener(
        maxSupportedZoomRatio: Float = DEFAULT_MAX_ZOOM_RATIO,
        listener: ((Float) -> Unit)? = null,
    ) {
        // 默认引擎无原生预放大能力，由通用的 AutoZoomController 负责兜底
    }

    override fun close() {
        // 默认无额外本地资源需要释放
    }

    companion object {
        const val DEFAULT_MAX_ZOOM_RATIO: Float = 4.0f
    }
}
