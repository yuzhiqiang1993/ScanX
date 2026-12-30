package com.yzq.zxing.zxingcpp

import android.graphics.Bitmap
import android.util.Log
import androidx.camera.core.ImageProxy
import com.yzq.zxing.core.decoder.BarcodeDecoder
import com.yzq.zxing.core.decoder.FrameGeometry
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeDecodeRequest
import com.yzq.zxing.core.model.BarcodeFormat
import com.yzq.zxing.core.model.BarcodePoint
import com.yzq.zxing.core.model.ScanSource
import com.yzq.zxing.core.model.ZxingException
import zxingcpp.BarcodeReader

/**
 * 基于官方 `io.github.zxing-cpp:android`（C++20 原生引擎）的高性能条码解码器
 *
 * 相比传统 Java ZXing，具备更高的抗模糊、抗倾斜、反色识别率和更低单帧延迟，
 * 且零拷贝直接消费 CameraX YUV 缓冲区与 16KB 内存页对齐。
 */
class ZxingCppDecoder : BarcodeDecoder {

    override val name: String = ENGINE_ID

    private val decodeLock = Any()
    private val reader = BarcodeReader()

    override suspend fun decode(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> = synchronized(decodeLock) {
        configureOptions(request)
        val originalCrop = imageProxy.cropRect
        val roi = request.roi
        if (roi != null && roi.isValid()) {
            val sensorCrop = FrameGeometry.mapDisplayRoiToSensorRect(
                sensorWidth = imageProxy.width,
                sensorHeight = imageProxy.height,
                rotationDegrees = imageProxy.imageInfo.rotationDegrees,
                displayRoi = roi,
            )
            if (sensorCrop.width() > 0 && sensorCrop.height() > 0) {
                imageProxy.setCropRect(sensorCrop)
            }
        }
        val rawList = try {
            runCatching { reader.read(imageProxy) }
                .onFailure { error ->
                    Log.e(TAG, "ZXing-C++ 解码相机帧失败", error)
                }
                .getOrElse { error ->
                    return Result.failure(ZxingException.ImageReadFailed("ZXing-C++ 解码异常", error))
                }
        } finally {
            imageProxy.setCropRect(originalCrop)
        }
        rawList.firstOrNull()?.toBarcodeData(ScanSource.CAMERA)?.let { data ->
            Result.success(data)
        } ?: Result.failure(ZxingException.NotFound())
    }

    override suspend fun decodeBitmap(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> = synchronized(decodeLock) {
        if (bitmap.width <= 0 || bitmap.height <= 0) {
            return Result.failure(ZxingException.InvalidArgument("位图尺寸无效"))
        }
        configureOptions(request)
        val rawList = runCatching { reader.read(bitmap) }
            .onFailure { error ->
                Log.e(TAG, "ZXing-C++ 解码 Bitmap 失败", error)
            }
            .getOrElse { error ->
                return Result.failure(ZxingException.ImageReadFailed("ZXing-C++ 图片解码异常", error))
            }
        rawList.firstOrNull()?.toBarcodeData(ScanSource.GALLERY)?.let { data ->
            Result.success(data)
        } ?: Result.failure(ZxingException.NotFound())
    }

    private fun configureOptions(request: BarcodeDecodeRequest) {
        val mappedFormats = request.formats.mapNotNull { format -> format.toCppFormat() }.toSet()
        reader.options = BarcodeReader.Options(
            formats = mappedFormats,
            tryHarder = true,
            tryRotate = true,
            tryInvert = request.tryInverted,
            tryDownscale = true,
            maxNumberOfSymbols = 1,
        )
    }

    private fun BarcodeReader.Result.toBarcodeData(source: ScanSource): BarcodeData? {
        val decodedText = text
        if (decodedText.isNullOrEmpty()) {
            return null
        }
        val points = listOf(
            BarcodePoint(position.topLeft.x.toFloat(), position.topLeft.y.toFloat()),
            BarcodePoint(position.topRight.x.toFloat(), position.topRight.y.toFloat()),
            BarcodePoint(position.bottomRight.x.toFloat(), position.bottomRight.y.toFloat()),
            BarcodePoint(position.bottomLeft.x.toFloat(), position.bottomLeft.y.toFloat()),
        )
        return BarcodeData(
            content = decodedText,
            format = format.toUnifiedFormat(),
            rawBytes = bytes,
            source = source,
            cornerPoints = points,
        )
    }

    private fun BarcodeFormat.toCppFormat(): BarcodeReader.Format? {
        return when (this) {
            BarcodeFormat.QR_CODE -> BarcodeReader.Format.QR_CODE
            BarcodeFormat.DATA_MATRIX -> BarcodeReader.Format.DATA_MATRIX
            BarcodeFormat.AZTEC -> BarcodeReader.Format.AZTEC
            BarcodeFormat.PDF_417 -> BarcodeReader.Format.PDF_417
            BarcodeFormat.EAN_13 -> BarcodeReader.Format.EAN_13
            BarcodeFormat.EAN_8 -> BarcodeReader.Format.EAN_8
            BarcodeFormat.UPC_A -> BarcodeReader.Format.UPC_A
            BarcodeFormat.UPC_E -> BarcodeReader.Format.UPC_E
            BarcodeFormat.CODE_128 -> BarcodeReader.Format.CODE_128
            BarcodeFormat.CODE_39 -> BarcodeReader.Format.CODE_39
            BarcodeFormat.CODE_93 -> BarcodeReader.Format.CODE_93
            BarcodeFormat.ITF -> BarcodeReader.Format.ITF
            BarcodeFormat.CODABAR -> BarcodeReader.Format.CODABAR
            BarcodeFormat.RSS_14 -> BarcodeReader.Format.DATA_BAR
            BarcodeFormat.RSS_EXPANDED -> BarcodeReader.Format.DATA_BAR_EXPANDED
            BarcodeFormat.UNKNOWN -> null
        }
    }

    private fun BarcodeReader.Format.toUnifiedFormat(): BarcodeFormat {
        return when (this) {
            BarcodeReader.Format.QR_CODE,
            BarcodeReader.Format.MICRO_QR_CODE,
            BarcodeReader.Format.RMQR_CODE -> BarcodeFormat.QR_CODE

            BarcodeReader.Format.DATA_MATRIX -> BarcodeFormat.DATA_MATRIX
            BarcodeReader.Format.AZTEC -> BarcodeFormat.AZTEC
            BarcodeReader.Format.PDF_417 -> BarcodeFormat.PDF_417
            BarcodeReader.Format.EAN_13 -> BarcodeFormat.EAN_13
            BarcodeReader.Format.EAN_8 -> BarcodeFormat.EAN_8
            BarcodeReader.Format.UPC_A -> BarcodeFormat.UPC_A
            BarcodeReader.Format.UPC_E -> BarcodeFormat.UPC_E
            BarcodeReader.Format.CODE_128 -> BarcodeFormat.CODE_128
            BarcodeReader.Format.CODE_39 -> BarcodeFormat.CODE_39
            BarcodeReader.Format.CODE_93 -> BarcodeFormat.CODE_93
            BarcodeReader.Format.ITF -> BarcodeFormat.ITF
            BarcodeReader.Format.CODABAR -> BarcodeFormat.CODABAR
            BarcodeReader.Format.DATA_BAR,
            BarcodeReader.Format.DATA_BAR_LIMITED -> BarcodeFormat.RSS_14

            BarcodeReader.Format.DATA_BAR_EXPANDED -> BarcodeFormat.RSS_EXPANDED
            else -> BarcodeFormat.UNKNOWN
        }
    }

    companion object {
        private const val TAG = "ZxingCppDecoder"
        const val ENGINE_ID: String = "zxing-cpp"
    }
}
