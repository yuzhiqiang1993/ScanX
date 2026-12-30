package com.yzq.zxing.core.decoder

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.Result as ZxingRawResult
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.yzq.zxing.core.model.BarcodeData
import com.yzq.zxing.core.model.BarcodeDecodeRequest
import com.yzq.zxing.core.model.BarcodeFormat
import com.yzq.zxing.core.model.BarcodePoint
import com.yzq.zxing.core.model.LuminanceFrame
import com.yzq.zxing.core.model.ScanSource
import com.yzq.zxing.core.model.ZxingException
import java.util.EnumMap

/**
 * 基于 `com.google.zxing:core` 的默认纯 Java 解码引擎
 *
 * 特点：零 native 体积、全平台兼容；内置 ROI 防越界钳位、缓冲区复用与反色码兜底识别。
 */
class ZxingJavaDecoder : BarcodeDecoder {

    override val name: String = ENGINE_ID

    private val decodeLock = Any()
    private val reader = MultiFormatReader()
    private var cachedFormats: Set<BarcodeFormat>? = null
    private var yBuffer: ByteArray? = null
    private var rotatedBuffer: ByteArray? = null

    override suspend fun decode(
        imageProxy: ImageProxy,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> = synchronized(decodeLock) {
        val rawFrame = FrameGeometry.extractLuminancePlane(imageProxy, yBuffer)
        yBuffer = rawFrame.data
        decodeLuminance(rawFrame, request, ScanSource.CAMERA)
    }

    /**
     * 解码单帧灰度亮度数据（供单测或无 CameraX 场景直接调用）
     */
    fun decodeLuminance(
        frame: LuminanceFrame,
        request: BarcodeDecodeRequest,
        source: ScanSource = ScanSource.CAMERA,
    ): Result<BarcodeData> = synchronized(decodeLock) {
        val rotated = FrameGeometry.rotateLuminance(frame, frame.rotationDegrees, rotatedBuffer)
        if (rotated.data !== frame.data) {
            rotatedBuffer = rotated.data
        }
        val crop = FrameGeometry.computeClampedCropRect(rotated.width, rotated.height, request.roi)
        if (crop.width() <= 0 || crop.height() <= 0) {
            return Result.failure(ZxingException.NotFound())
        }
        val luminanceSource = PlanarYUVLuminanceSource(
            rotated.data,
            rotated.width,
            rotated.height,
            crop.left,
            crop.top,
            crop.width(),
            crop.height(),
            false,
        )
        decodeLuminanceSource(luminanceSource, request, source)
    }

    override suspend fun decodeBitmap(
        bitmap: Bitmap,
        request: BarcodeDecodeRequest,
    ): Result<BarcodeData> = synchronized(decodeLock) {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) {
            return Result.failure(ZxingException.InvalidArgument("位图尺寸无效: ${width}x${height}"))
        }
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val luminanceSource = RGBLuminanceSource(width, height, pixels)
        decodeLuminanceSource(luminanceSource, request, ScanSource.GALLERY)
    }

    private fun decodeLuminanceSource(
        luminanceSource: LuminanceSource,
        request: BarcodeDecodeRequest,
        source: ScanSource,
    ): Result<BarcodeData> {
        applyHintsIfNeeded(request.formats)
        val primary = decodeSingleSource(luminanceSource)
        if (primary != null) {
            return Result.success(primary.toBarcodeData(source))
        }
        if (request.tryInverted) {
            val inverted = decodeSingleSource(luminanceSource.invert())
            if (inverted != null) {
                return Result.success(inverted.toBarcodeData(source))
            }
        }
        return Result.failure(ZxingException.NotFound())
    }

    private fun decodeSingleSource(luminanceSource: LuminanceSource): ZxingRawResult? {
        val hybridResult = decodeWithBinarizer(BinaryBitmap(HybridBinarizer(luminanceSource)))
        if (hybridResult != null) {
            return hybridResult
        }
        return decodeWithBinarizer(BinaryBitmap(GlobalHistogramBinarizer(luminanceSource)))
    }

    private fun decodeWithBinarizer(binaryBitmap: BinaryBitmap): ZxingRawResult? {
        return try {
            reader.decodeWithState(binaryBitmap)
        } catch (ignored: ReaderException) {
            // 未命中属于高频正常分支，不打印噪音日志
            null
        } finally {
            reader.reset()
        }
    }

    private fun applyHintsIfNeeded(formats: Set<BarcodeFormat>) {
        if (cachedFormats == formats) {
            return
        }
        val mapped = formats.mapNotNull { item -> item.toZxingFormat() }
        val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java)
        if (mapped.isNotEmpty()) {
            hints[DecodeHintType.POSSIBLE_FORMATS] = mapped
        }
        hints[DecodeHintType.CHARACTER_SET] = CHARSET_UTF8
        hints[DecodeHintType.TRY_HARDER] = true
        reader.setHints(hints)
        cachedFormats = formats
    }

    private fun ZxingRawResult.toBarcodeData(source: ScanSource): BarcodeData {
        val points = resultPoints
            ?.filterNotNull()
            ?.map { point -> BarcodePoint(point.x, point.y) }
            .orEmpty()
        return BarcodeData(
            content = text,
            format = barcodeFormat.toUnifiedFormat(),
            rawBytes = rawBytes,
            source = source,
            cornerPoints = points,
        )
    }

    companion object {
        const val ENGINE_ID: String = "zxing-java"
        private const val CHARSET_UTF8: String = "UTF-8"

        internal fun BarcodeFormat.toZxingFormat(): com.google.zxing.BarcodeFormat? {
            return when (this) {
                BarcodeFormat.QR_CODE -> com.google.zxing.BarcodeFormat.QR_CODE
                BarcodeFormat.DATA_MATRIX -> com.google.zxing.BarcodeFormat.DATA_MATRIX
                BarcodeFormat.AZTEC -> com.google.zxing.BarcodeFormat.AZTEC
                BarcodeFormat.PDF_417 -> com.google.zxing.BarcodeFormat.PDF_417
                BarcodeFormat.EAN_13 -> com.google.zxing.BarcodeFormat.EAN_13
                BarcodeFormat.EAN_8 -> com.google.zxing.BarcodeFormat.EAN_8
                BarcodeFormat.UPC_A -> com.google.zxing.BarcodeFormat.UPC_A
                BarcodeFormat.UPC_E -> com.google.zxing.BarcodeFormat.UPC_E
                BarcodeFormat.CODE_128 -> com.google.zxing.BarcodeFormat.CODE_128
                BarcodeFormat.CODE_39 -> com.google.zxing.BarcodeFormat.CODE_39
                BarcodeFormat.CODE_93 -> com.google.zxing.BarcodeFormat.CODE_93
                BarcodeFormat.ITF -> com.google.zxing.BarcodeFormat.ITF
                BarcodeFormat.CODABAR -> com.google.zxing.BarcodeFormat.CODABAR
                BarcodeFormat.RSS_14 -> com.google.zxing.BarcodeFormat.RSS_14
                BarcodeFormat.RSS_EXPANDED -> com.google.zxing.BarcodeFormat.RSS_EXPANDED
                BarcodeFormat.UNKNOWN -> null
            }
        }

        internal fun com.google.zxing.BarcodeFormat.toUnifiedFormat(): BarcodeFormat {
            return when (this) {
                com.google.zxing.BarcodeFormat.QR_CODE -> BarcodeFormat.QR_CODE
                com.google.zxing.BarcodeFormat.DATA_MATRIX -> BarcodeFormat.DATA_MATRIX
                com.google.zxing.BarcodeFormat.AZTEC -> BarcodeFormat.AZTEC
                com.google.zxing.BarcodeFormat.PDF_417 -> BarcodeFormat.PDF_417
                com.google.zxing.BarcodeFormat.EAN_13 -> BarcodeFormat.EAN_13
                com.google.zxing.BarcodeFormat.EAN_8 -> BarcodeFormat.EAN_8
                com.google.zxing.BarcodeFormat.UPC_A -> BarcodeFormat.UPC_A
                com.google.zxing.BarcodeFormat.UPC_E -> BarcodeFormat.UPC_E
                com.google.zxing.BarcodeFormat.CODE_128 -> BarcodeFormat.CODE_128
                com.google.zxing.BarcodeFormat.CODE_39 -> BarcodeFormat.CODE_39
                com.google.zxing.BarcodeFormat.CODE_93 -> BarcodeFormat.CODE_93
                com.google.zxing.BarcodeFormat.ITF -> BarcodeFormat.ITF
                com.google.zxing.BarcodeFormat.CODABAR -> BarcodeFormat.CODABAR
                com.google.zxing.BarcodeFormat.RSS_14 -> BarcodeFormat.RSS_14
                com.google.zxing.BarcodeFormat.RSS_EXPANDED -> BarcodeFormat.RSS_EXPANDED
                else -> BarcodeFormat.UNKNOWN
            }
        }
    }
}
