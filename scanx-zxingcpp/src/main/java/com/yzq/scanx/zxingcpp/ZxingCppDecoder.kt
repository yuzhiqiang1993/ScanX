package com.yzq.scanx.zxingcpp

import android.graphics.Bitmap
import android.util.Log
import androidx.camera.core.ImageProxy
import com.yzq.scanx.core.decoder.BarcodeDecoder
import com.yzq.scanx.core.decoder.FrameGeometry
import com.yzq.scanx.core.decoder.PreviewCoordinateMapper
import com.yzq.scanx.core.model.BarcodeData
import com.yzq.scanx.core.model.BarcodeDecodeRequest
import com.yzq.scanx.core.model.BarcodeFormat
import com.yzq.scanx.core.model.BarcodeFrameResult
import com.yzq.scanx.core.model.BarcodePoint
import com.yzq.scanx.core.model.ScanSource
import com.yzq.scanx.core.model.ScanXException
import zxingcpp.BarcodeReader

/**
 * 基于官方 `io.github.zxing-cpp:android`（C++20 原生引擎）的高性能多码解码器
 *
 * 支持单帧多码识别、0°/90°/180°/270° 全方向一维码与二维码、反色码、ROI 偏移回补与 16KB 内存页对齐。
 */
class ZxingCppDecoder : BarcodeDecoder {

    override val name: String = ENGINE_ID

    private val decodeLock = Any()
    private val reader = BarcodeReader()

    override suspend fun decode(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> = decodeAll(imageProxy, request).map { frame ->
        frame.barcodes.first()
    }

    override suspend fun decodeAll(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeFrameResult> = synchronized(decodeLock) {
        configureOptions(request)
        val rotation = FrameGeometry.normalizeRotation(imageProxy.imageInfo.rotationDegrees)
        val (uprightWidth, uprightHeight) = resolveUprightSize(imageProxy, rotation)
        val originalCrop = imageProxy.cropRect
        val (uprightOffsetX, uprightOffsetY) = applyDisplayRoi(
            imageProxy = imageProxy,
            rotation = rotation,
            uprightWidth = uprightWidth,
            uprightHeight = uprightHeight,
            request = request,
        )

        val rawList = try {
            runCatching { reader.read(imageProxy) }
                .onFailure { error ->
                    Log.e(TAG, "ZXing-C++ 解码相机帧失败", error)
                }
                .getOrElse { error ->
                    return Result.failure(ScanXException.ImageReadFailed("ZXing-C++ 解码异常", error))
                }
        } finally {
            imageProxy.setCropRect(originalCrop)
        }

        val barcodes = rawList.mapNotNull { item ->
            item.toBarcodeData(
                source = ScanSource.CAMERA,
                offsetX = uprightOffsetX,
                offsetY = uprightOffsetY,
                uprightWidth = uprightWidth,
                uprightHeight = uprightHeight,
            )
        }
        if (barcodes.isEmpty()) {
            Result.failure(ScanXException.NotFound())
        } else {
            Result.success(BarcodeFrameResult(barcodes, uprightWidth, uprightHeight))
        }
    }

    private fun resolveUprightSize(imageProxy: ImageProxy, rotation: Int): Pair<Int, Int> {
        return if (rotation == 90 || rotation == 270) {
            Pair(imageProxy.height, imageProxy.width)
        } else {
            Pair(imageProxy.width, imageProxy.height)
        }
    }

    private fun applyDisplayRoi(
        imageProxy: ImageProxy,
        rotation: Int,
        uprightWidth: Int,
        uprightHeight: Int,
        request: BarcodeDecodeRequest,
    ): Pair<Float, Float> {
        val roi = request.roi ?: return Pair(0f, 0f)
        if (!roi.isValid()) {
            return Pair(0f, 0f)
        }
        val sensorCrop = FrameGeometry.mapDisplayRoiToSensorRect(
            sensorWidth = imageProxy.width,
            sensorHeight = imageProxy.height,
            rotationDegrees = rotation,
            displayRoi = roi,
        )
        if (sensorCrop.width() <= 0 || sensorCrop.height() <= 0) {
            return Pair(0f, 0f)
        }
        imageProxy.setCropRect(sensorCrop)
        val uprightCrop = FrameGeometry.computeClampedCropRect(uprightWidth, uprightHeight, roi)
        return Pair(uprightCrop.left.toFloat(), uprightCrop.top.toFloat())
    }

    override suspend fun decodeBitmap(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> = decodeBitmapAll(bitmap, request).map { frame ->
        frame.barcodes.first()
    }

    override suspend fun decodeBitmapAll(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeFrameResult> = synchronized(decodeLock) {
        if (bitmap.width <= 0 || bitmap.height <= 0) {
            return Result.failure(ScanXException.InvalidArgument("位图尺寸无效"))
        }
        configureOptions(request)
        val rawList = runCatching { reader.read(bitmap) }
            .onFailure { error ->
                Log.e(TAG, "ZXing-C++ 解码 Bitmap 失败", error)
            }
            .getOrElse { error ->
                return Result.failure(ScanXException.ImageReadFailed("ZXing-C++ 图片解码异常", error))
            }
        val barcodes = rawList.mapNotNull { item ->
            item.toBarcodeData(
                source = ScanSource.GALLERY,
                offsetX = 0f,
                offsetY = 0f,
                uprightWidth = bitmap.width,
                uprightHeight = bitmap.height,
            )
        }
        if (barcodes.isEmpty()) {
            Result.failure(ScanXException.NotFound())
        } else {
            Result.success(BarcodeFrameResult(barcodes, bitmap.width, bitmap.height))
        }
    }

    private fun configureOptions(request: BarcodeDecodeRequest) {
        val mappedFormats = request.formats.mapNotNull { format -> format.toCppFormat() }.toSet()
        reader.options = BarcodeReader.Options(
            formats = mappedFormats,
            tryHarder = true,
            tryRotate = true,
            tryInvert = request.tryInverted,
            tryDownscale = true,
            maxNumberOfSymbols = request.maxBarcodes.coerceAtLeast(1),
        )
    }

    private fun BarcodeReader.Result.toBarcodeData(
        source: ScanSource,
        offsetX: Float,
        offsetY: Float,
        uprightWidth: Int,
        uprightHeight: Int,
    ): BarcodeData? {
        val decodedText = text
        if (decodedText.isNullOrEmpty()) {
            return null
        }
        val points = listOf(
            BarcodePoint(position.topLeft.x.toFloat() + offsetX, position.topLeft.y.toFloat() + offsetY),
            BarcodePoint(position.topRight.x.toFloat() + offsetX, position.topRight.y.toFloat() + offsetY),
            BarcodePoint(position.bottomRight.x.toFloat() + offsetX, position.bottomRight.y.toFloat() + offsetY),
            BarcodePoint(position.bottomLeft.x.toFloat() + offsetX, position.bottomLeft.y.toFloat() + offsetY),
        )
        val geometry = PreviewCoordinateMapper.buildNormalizedGeometry(
            pixelPoints = points,
            uprightWidth = uprightWidth,
            uprightHeight = uprightHeight,
        )
        return BarcodeData(
            content = decodedText,
            format = format.toUnifiedFormat(),
            rawBytes = bytes,
            source = source,
            cornerPoints = points,
            boundingBox = geometry.first,
            normalizedCornerPoints = geometry.second,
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
