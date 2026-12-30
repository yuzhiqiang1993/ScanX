package com.yzq.zxing.core.decoder

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeDecodeRequest
import java.io.Closeable

/**
 * 可插拔条码解码引擎统一接口
 *
 * 所有内置引擎（ZXing-Java、ZXing-C++、ML Kit）及第三方自定义引擎均实现此接口。
 * 调用方在单次 [decode] 期间不需要关闭 [ImageProxy]，由外层分析器统一释放。
 */
interface BarcodeDecoder : Closeable {

    /** 引擎唯一标识名称，如 "zxing-java"、"zxing-cpp"、"mlkit" */
    val name: String

    /**
     * 解码单帧相机实时图像
     *
     * @param imageProxy CameraX 提供的当前预览帧（调用方负责最终 close）
     * @param request 本次解码的码制、ROI 与反色参数
     * @return 成功返回 [BarcodeData]；未识别或出错返回携带语义异常的失败结果
     */
    suspend fun decode(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData>

    /**
     * 解码静态位图（常用于相册识图）
     *
     * @param bitmap 待识别的静态图片
     * @param request 解码参数
     * @return 成功返回 [BarcodeData]；未识别或出错返回失败结果
     */
    suspend fun decodeBitmap(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData>

    override fun close() {
        // 默认无额外本地资源需要释放
    }
}
